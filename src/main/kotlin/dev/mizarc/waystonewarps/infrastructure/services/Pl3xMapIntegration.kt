package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.api.events.WarpCreateEvent
import dev.mizarc.waystonewarps.api.events.WarpDeleteEvent
import dev.mizarc.waystonewarps.api.events.WarpUpdateEvent
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import net.pl3x.map.core.Pl3xMap
import net.pl3x.map.core.image.IconImage
import net.pl3x.map.core.markers.layer.SimpleLayer
import net.pl3x.map.core.markers.marker.Marker
import net.pl3x.map.core.markers.option.Options
import net.pl3x.map.core.world.World as MapWorld
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID
import java.util.function.Consumer
import java.util.function.Supplier
import javax.imageio.ImageIO

/**
 * Shows waystones as markers on Pl3xMap.
 *
 * This class is only ever created when the Pl3xMap plugin is installed, so it is safe for it to reference Pl3xMap
 * classes directly. It must never be referenced from code that runs without Pl3xMap.
 *
 * How it works (the same events as [BlueMapIntegration], [DynmapIntegration] and [SquaremapIntegration]):
 *  - Every world Pl3xMap maps gets a layer `waystonewarps` holding one icon marker per visible waystone.
 *  - The plugin's own events keep the markers in sync:
 *      WarpCreateEvent -> add, WarpUpdateEvent -> re-add (rename, move, lock, icon, skin), WarpDeleteEvent -> remove.
 *
 * Pl3xMap fills its world registry some time after it enables, and `/map reload` makes new world objects, which
 * throws our layers away. So, as with squaremap, a layer that is missing is simply made again, filled from the
 * waystones, by whichever comes first: a waystone event for that world or the check that runs every [SYNC_TICKS]
 * ticks. That check also picks up worlds Pl3xMap starts mapping later. A layer that exists is never touched by it.
 *
 * All settings live under the `pl3xmap:` section of config.yml.
 */
class Pl3xMapIntegration(
    private val plugin: WaystoneWarps,
    private val warpRepository: WarpRepository
) : Listener {

    private companion object {
        const val LAYER_KEY = "waystonewarps"

        // How often missing layers are looked for: 30 seconds.
        const val SYNC_TICKS = 600L

        // Fill colour of the built-in icon when the waystone's name has no colour code.
        const val DEFAULT_ICON_COLOUR = 0x8FD3FF

        // Key the custom icon is registered under.
        const val CUSTOM_ICON_KEY = "waystonewarps_custom"
    }

    // Settings, read once when the integration is created.
    private val layerLabel = plugin.config.getString("pl3xmap.marker_set_label") ?: "Waystones"
    private val showOwner = plugin.config.getBoolean("pl3xmap.show_owner", true)
    private val iconSetting = plugin.config.getString("pl3xmap.icon")?.trim() ?: ""
    private val iconSize = plugin.config.getInt("pl3xmap.icon_size", 20).coerceIn(8, 64)
    private val hideByDefault = plugin.config.getBoolean("pl3xmap.hide_by_default", false)
    private val visibleAccessLevels: Set<WarpAccess> = plugin.config.getStringList("pl3xmap.show_access_levels")
        .mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .toSet()

    // The custom icon image, read once; null when none is set or it could not be read.
    private val customIcon: BufferedImage? by lazy { loadCustomIcon() }

    private var syncTask: ScheduledTask? = null

    // Worlds already reported as missing from Pl3xMap's registry, so the 30-second check warns only once.
    private val reportedMissing: MutableSet<String> = HashSet()

    /** Starts listening for waystone events and keeping the layers present. */
    fun enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        // The first run is on the next tick, which is after Pl3xMap has enabled (it is a soft dependency). If its
        // worlds are not ready yet, the next run 30 seconds later finds them.
        syncTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, Consumer { syncWorlds() }, 1L, SYNC_TICKS)
    }

    /** Stops listening and removes our layers from Pl3xMap. */
    fun disable() {
        syncTask?.cancel()
        syncTask = null
        HandlerList.unregisterAll(this)

        val api = pl3xmap() ?: return
        try {
            for (mapWorld in api.getWorldRegistry().values()) {
                val registry = mapWorld.getLayerRegistry()
                if (registry.has(LAYER_KEY)) registry.unregister(LAYER_KEY)
            }
        } catch (ignored: Exception) {
            // Pl3xMap may already be shutting down; nothing left to clean up.
        }
    }

    /** The Pl3xMap API, or null while Pl3xMap has not started (or has stopped). */
    private fun pl3xmap(): Pl3xMap? {
        return try {
            Pl3xMap.api()
        } catch (e: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Keeping the layers present
    // ---------------------------------------------------------------------------------------------

    /** Makes sure every loaded world that Pl3xMap maps has our layer. Runs on the global thread. */
    private fun syncWorlds() {
        val api = pl3xmap() ?: return
        for (world in Bukkit.getWorlds()) {
            try {
                ensureLayer(api, world)
            } catch (e: Exception) {
                plugin.logger.warning("Pl3xMap: could not set up the waystone layer for world '${world.name}': $e")
            }
        }
    }

    /** Pl3xMap's own object for [world], or null when it does not list the world. */
    private fun mapWorldOf(api: Pl3xMap, world: World): MapWorld? {
        val registry = api.getWorldRegistry()
        val worlds = registry.values()
        if (worlds.isEmpty()) return null
        val matched = MapMarkerText.matchWorldName(worlds.map { it.name }, world.name, world.key.toString())
        if (matched == null) {
            if (reportedMissing.add(world.name)) {
                plugin.logger.info("Pl3xMap does not list the world '${world.name}' (it lists ${worlds.map { it.name }}), " +
                    "so it gets no waystone markers.")
            }
            return null
        }
        return worlds.firstOrNull { it.name == matched }
    }

    /**
     * Our layer of [world], made and filled from the waystones when it does not exist yet. Null when Pl3xMap does not
     * map the world (not listed, or disabled for it in Pl3xMap's config).
     */
    private fun ensureLayer(api: Pl3xMap, world: World): SimpleLayer? {
        val mapWorld = mapWorldOf(api, world) ?: return null
        if (!mapWorld.isEnabled) return null
        val registry = mapWorld.getLayerRegistry()
        if (registry.has(LAYER_KEY)) return registry.get(LAYER_KEY) as? SimpleLayer

        val layer = SimpleLayer(LAYER_KEY, Supplier { layerLabel })
        layer.setDefaultHidden(hideByDefault)
        layer.setShowControls(true)
        registry.register(LAYER_KEY, layer)

        var added = 0
        for (warp in warpRepository.getAll()) {
            if (warp.worldId != world.uid || warp.accessLevel !in visibleAccessLevels) continue
            try {
                putMarker(api, layer, warp)
                added++
            } catch (e: Exception) {
                plugin.logger.warning("Pl3xMap: failed to add marker for waystone '${warp.name}': $e")
            }
        }
        plugin.logger.info("Pl3xMap: added markers for $added waystone(s) in world '${world.name}'.")
        return layer
    }

    // ---------------------------------------------------------------------------------------------
    // Waystone events
    // ---------------------------------------------------------------------------------------------

    @EventHandler
    fun onWarpCreated(event: WarpCreateEvent) {
        addMarker(event.warp)
    }

    @EventHandler
    fun onWarpUpdated(event: WarpUpdateEvent) {
        // Remove first so moves between worlds and access changes (e.g. made private) are handled.
        val api = pl3xmap() ?: return
        removeMarker(api, event.newWarp.id)
        addMarker(event.newWarp)
    }

    @EventHandler
    fun onWarpDeleted(event: WarpDeleteEvent) {
        val api = pl3xmap() ?: return
        removeMarker(api, event.warp.id)
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    private fun addMarker(warp: Warp) {
        val api = pl3xmap() ?: return
        if (warp.accessLevel !in visibleAccessLevels) return
        val world = Bukkit.getWorld(warp.worldId) ?: return
        try {
            val layer = ensureLayer(api, world) ?: return
            putMarker(api, layer, warp)
        } catch (e: Exception) {
            plugin.logger.warning("Pl3xMap: failed to add marker for waystone '${warp.name}': $e")
        }
    }

    private fun removeMarker(api: Pl3xMap, warpId: UUID) {
        try {
            for (mapWorld in api.getWorldRegistry().values()) {
                val registry = mapWorld.getLayerRegistry()
                if (!registry.has(LAYER_KEY)) continue
                (registry.get(LAYER_KEY) as? SimpleLayer)?.removeMarker(warpId.toString())
            }
        } catch (e: Exception) {
            plugin.logger.warning("Pl3xMap: failed to remove the marker of waystone $warpId: $e")
        }
    }

    /** Puts (or replaces) the waystone's icon in [layer]. */
    private fun putMarker(api: Pl3xMap, layer: SimpleLayer, warp: Warp) {
        val displayName = MapMarkerText.plainName(warp.name)
        val fill = MapMarkerText.firstColour(warp.name) ?: DEFAULT_ICON_COLOUR
        val ownerName = if (showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
        val detail = MapMarkerText.popupHtml(displayName, ownerName, warp.position.x, warp.position.y, warp.position.z)

        // Pl3xMap's map is flat, so a marker only has x and z. It sits in the middle of the block.
        val key = warp.id.toString()
        val size = iconSize.toDouble()
        val marker = Marker.icon(key, warp.position.x + 0.5, warp.position.z + 0.5, iconKey(api, fill), size, size)
        marker.setOptions(
            Options.Builder()
                .tooltipContent(MapMarkerText.escapeHtml(displayName))
                .popupContent(detail)
        )
        layer.removeMarker(key)
        layer.addMarker(marker)
    }

    // ---------------------------------------------------------------------------------------------
    // Icon
    // ---------------------------------------------------------------------------------------------

    /**
     * The registered image to use. With a custom icon set that one, otherwise a small diamond coloured to match the
     * waystone's name, made once per colour and size. Pl3xMap keeps registered images on disk, but the check is
     * cheap, so it is done every time instead of trusting that.
     */
    private fun iconKey(api: Pl3xMap, fill: Int): String {
        val custom = customIcon
        val key: String
        val image: () -> BufferedImage
        if (custom != null) {
            key = CUSTOM_ICON_KEY
            image = { custom }
        } else {
            key = "waystonewarps_icon_${iconSize}_${"%06x".format(fill)}"
            image = { buildIconImage(fill) }
        }
        val registry = api.getIconRegistry()
        if (!registry.has(key)) registry.register(key, IconImage(key, image(), "png"))
        return key
    }

    /**
     * pl3xmap.icon = ""          -> small built-in diamond, coloured to match the waystone name
     * anything else              -> the name of a PNG file inside the plugin's data folder (for example
     *                               "waystone.png"), used for every waystone
     */
    private fun loadCustomIcon(): BufferedImage? {
        if (iconSetting.isEmpty()) return null
        return try {
            val folder = plugin.dataFolder.canonicalFile
            val file = File(folder, iconSetting).canonicalFile
            if (!file.path.startsWith(folder.path + File.separator)) {
                plugin.logger.warning("Pl3xMap: pl3xmap.icon must name a file inside the plugin folder, " +
                    "using the built-in icon instead.")
                return null
            }
            ImageIO.read(file) ?: run {
                plugin.logger.warning("Pl3xMap: '$iconSetting' (pl3xmap.icon) is not an image Pl3xMap can " +
                    "read, using the built-in icon instead.")
                null
            }
        } catch (e: Exception) {
            plugin.logger.warning("Pl3xMap: could not read the icon '$iconSetting' (pl3xmap.icon), using the " +
                "built-in icon instead: $e")
            null
        }
    }

    /** A small diamond with a dot in the middle, the same look as the BlueMap and squaremap icons. */
    private fun buildIconImage(fill: Int): BufferedImage {
        val image = BufferedImage(iconSize, iconSize, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            // Drawn on the same 24 by 24 grid as the BlueMap icon, scaled to the icon size.
            val scale = iconSize / 24.0
            val diamond = Path2D.Double().apply {
                moveTo(12.0 * scale, 1.5 * scale)
                lineTo(22.5 * scale, 12.0 * scale)
                lineTo(12.0 * scale, 22.5 * scale)
                lineTo(1.5 * scale, 12.0 * scale)
                closePath()
            }
            val line = Color(MapMarkerText.outlineColour(fill))
            graphics.color = Color(fill)
            graphics.fill(diamond)
            graphics.color = line
            graphics.stroke = BasicStroke((2.0 * scale).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            graphics.draw(diamond)
            graphics.fill(Ellipse2D.Double(9.0 * scale, 9.0 * scale, 6.0 * scale, 6.0 * scale))
        } finally {
            graphics.dispose()
        }
        return image
    }
}