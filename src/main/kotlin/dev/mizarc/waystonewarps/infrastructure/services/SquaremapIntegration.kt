package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.api.events.WarpCreateEvent
import dev.mizarc.waystonewarps.api.events.WarpDeleteEvent
import dev.mizarc.waystonewarps.api.events.WarpUpdateEvent
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import xyz.jpenilla.squaremap.api.BukkitAdapter
import xyz.jpenilla.squaremap.api.Key
import xyz.jpenilla.squaremap.api.Point
import xyz.jpenilla.squaremap.api.SimpleLayerProvider
import xyz.jpenilla.squaremap.api.Squaremap
import xyz.jpenilla.squaremap.api.SquaremapProvider
import xyz.jpenilla.squaremap.api.marker.Marker
import xyz.jpenilla.squaremap.api.marker.MarkerOptions
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.BasicStroke
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID
import java.util.function.Consumer
import javax.imageio.ImageIO

/**
 * Shows waystones as markers on squaremap.
 *
 * This class is only ever created when the squaremap plugin is installed, so it is safe for it to reference
 * squaremap classes directly. It must never be referenced from code that runs without squaremap.
 *
 * How it works (the same events as [BlueMapIntegration] and [DynmapIntegration]):
 *  - Every world squaremap maps gets a layer `waystonewarps` holding one icon marker per visible waystone.
 *  - The plugin's own events keep the markers in sync:
 *      WarpCreateEvent -> add, WarpUpdateEvent -> re-add (rename, move, lock, icon, skin), WarpDeleteEvent -> remove.
 *
 * Squaremap has no "I (re)loaded" event, and `/squaremap reload` throws its map worlds, and so our layers, away. So
 * a layer that is missing is simply made again, filled from the waystones, by whichever comes first: a waystone
 * event for that world or the check that runs every [SYNC_TICKS] ticks. That check also picks up worlds loaded after
 * startup. A layer that exists is never touched by the check.
 *
 * All settings live under the `squaremap:` section of config.yml.
 */
class SquaremapIntegration(
    private val plugin: WaystoneWarps,
    private val warpRepository: WarpRepository
) : Listener {

    private companion object {
        val LAYER_KEY: Key = Key.of("waystonewarps")

        // How often missing layers are looked for: 30 seconds.
        const val SYNC_TICKS = 600L

        // Fill colour of the built-in icon when the waystone's name has no colour code.
        const val DEFAULT_ICON_COLOUR = 0x8FD3FF

        // Name (without the extension) the custom icon is registered under.
        const val CUSTOM_ICON_NAME = "waystonewarps_custom"
    }

    // Settings, read once when the integration is created.
    private val layerLabel = plugin.config.getString("squaremap.marker_set_label") ?: "Waystones"
    private val showOwner = plugin.config.getBoolean("squaremap.show_owner", true)
    private val iconSetting = plugin.config.getString("squaremap.icon")?.trim() ?: ""
    private val iconSize = plugin.config.getInt("squaremap.icon_size", 20).coerceIn(8, 64)
    private val hideByDefault = plugin.config.getBoolean("squaremap.hide_by_default", false)
    private val visibleAccessLevels: Set<WarpAccess> = plugin.config.getStringList("squaremap.show_access_levels")
        .mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .toSet()

    // The custom icon image, read once; null when none is set or it could not be read.
    private val customIcon: BufferedImage? by lazy { loadCustomIcon() }

    private var syncTask: ScheduledTask? = null

    /** Starts listening for waystone events and keeping the layers present. */
    fun enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        // The first run is on the next tick, which is after squaremap has enabled (it is a soft dependency).
        syncTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, Consumer { syncWorlds() }, 1L, SYNC_TICKS)
    }

    /** Stops listening and removes our layers from squaremap. */
    fun disable() {
        syncTask?.cancel()
        syncTask = null
        HandlerList.unregisterAll(this)

        val api = squaremap() ?: return
        try {
            for (mapWorld in api.mapWorlds()) {
                if (mapWorld.layerRegistry().hasEntry(LAYER_KEY)) mapWorld.layerRegistry().unregister(LAYER_KEY)
            }
        } catch (ignored: Exception) {
            // Squaremap may already be shutting down; nothing left to clean up.
        }
    }

    /** The squaremap API, or null while squaremap is not loaded. */
    private fun squaremap(): Squaremap? {
        return try {
            SquaremapProvider.get()
        } catch (e: IllegalStateException) {
            null
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Keeping the layers present
    // ---------------------------------------------------------------------------------------------

    /** Makes sure every loaded world that squaremap maps has our layer. Runs on the global thread. */
    private fun syncWorlds() {
        val api = squaremap() ?: return
        for (world in Bukkit.getWorlds()) {
            try {
                ensureLayer(api, world)
            } catch (e: Exception) {
                plugin.logger.warning("Squaremap: could not set up the waystone layer for world '${world.name}': $e")
            }
        }
    }

    /**
     * Our layer of [world], made and filled from the waystones when it does not exist yet. Null when squaremap does
     * not map the world (it is disabled for it in squaremap's config).
     */
    private fun ensureLayer(api: Squaremap, world: World): SimpleLayerProvider? {
        val mapWorld = api.getWorldIfEnabled(BukkitAdapter.worldIdentifier(world)).orElse(null) ?: return null
        val registry = mapWorld.layerRegistry()
        if (registry.hasEntry(LAYER_KEY)) return registry.get(LAYER_KEY) as? SimpleLayerProvider

        val layer = SimpleLayerProvider.builder(layerLabel)
            .defaultHidden(hideByDefault)
            .showControls(true)
            .build()
        registry.register(LAYER_KEY, layer)

        var added = 0
        for (warp in warpRepository.getAll()) {
            if (warp.worldId != world.uid || warp.accessLevel !in visibleAccessLevels) continue
            try {
                putMarker(api, layer, warp)
                added++
            } catch (e: Exception) {
                plugin.logger.warning("Squaremap: failed to add marker for waystone '${warp.name}': $e")
            }
        }
        plugin.logger.info("Squaremap: added markers for $added waystone(s) in world '${world.name}'.")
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
        val api = squaremap() ?: return
        removeMarker(api, event.newWarp.id)
        addMarker(event.newWarp)
    }

    @EventHandler
    fun onWarpDeleted(event: WarpDeleteEvent) {
        val api = squaremap() ?: return
        removeMarker(api, event.warp.id)
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    private fun addMarker(warp: Warp) {
        val api = squaremap() ?: return
        if (warp.accessLevel !in visibleAccessLevels) return
        val world = Bukkit.getWorld(warp.worldId) ?: return
        try {
            val layer = ensureLayer(api, world) ?: return
            putMarker(api, layer, warp)
        } catch (e: Exception) {
            plugin.logger.warning("Squaremap: failed to add marker for waystone '${warp.name}': $e")
        }
    }

    private fun removeMarker(api: Squaremap, warpId: UUID) {
        val key = Key.of(warpId.toString())
        for (mapWorld in api.mapWorlds()) {
            val registry = mapWorld.layerRegistry()
            if (!registry.hasEntry(LAYER_KEY)) continue
            (registry.get(LAYER_KEY) as? SimpleLayerProvider)?.removeMarker(key)
        }
    }

    /** Puts (or replaces) the waystone's icon in [layer]. */
    private fun putMarker(api: Squaremap, layer: SimpleLayerProvider, warp: Warp) {
        val displayName = MapMarkerText.plainName(warp.name)
        val fill = MapMarkerText.firstColour(warp.name) ?: DEFAULT_ICON_COLOUR
        val ownerName = if (showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
        val detail = MapMarkerText.popupHtml(displayName, ownerName, warp.position.x, warp.position.y, warp.position.z)

        // Squaremap's map is flat, so a marker only has x and z. It sits in the middle of the block.
        val marker = Marker.icon(
            Point.of(warp.position.x + 0.5, warp.position.z + 0.5),
            iconKey(api, fill),
            iconSize
        )
        marker.markerOptions(
            MarkerOptions.builder()
                .hoverTooltip(MapMarkerText.escapeHtml(displayName))
                .clickTooltip(detail)
        )
        layer.addMarker(Key.of(warp.id.toString()), marker)
    }

    // ---------------------------------------------------------------------------------------------
    // Icon
    // ---------------------------------------------------------------------------------------------

    /**
     * The registered image to use. With a custom icon set that one, otherwise a small diamond coloured to match the
     * waystone's name, made once per colour and size. Squaremap keeps registered images until the server stops, but
     * the check is cheap, so it is done every time instead of trusting that.
     */
    private fun iconKey(api: Squaremap, fill: Int): Key {
        val custom = customIcon
        val key: Key
        val image: () -> BufferedImage
        if (custom != null) {
            key = Key.of(CUSTOM_ICON_NAME)
            image = { custom }
        } else {
            key = Key.of("waystonewarps_icon_${iconSize}_${"%06x".format(fill)}")
            image = { buildIconImage(fill) }
        }
        if (!api.iconRegistry().hasEntry(key)) api.iconRegistry().register(key, image())
        return key
    }

    /**
     * squaremap.icon = ""          -> small built-in diamond, coloured to match the waystone name
     * anything else                -> the name of a PNG file inside the plugin's data folder (for example
     *                                 "waystone.png"), used for every waystone
     */
    private fun loadCustomIcon(): BufferedImage? {
        if (iconSetting.isEmpty()) return null
        return try {
            val folder = plugin.dataFolder.canonicalFile
            val file = File(folder, iconSetting).canonicalFile
            if (!file.path.startsWith(folder.path + File.separator)) {
                plugin.logger.warning("Squaremap: squaremap.icon must name a file inside the plugin folder, " +
                    "using the built-in icon instead.")
                return null
            }
            ImageIO.read(file) ?: run {
                plugin.logger.warning("Squaremap: '$iconSetting' (squaremap.icon) is not an image squaremap can " +
                    "read, using the built-in icon instead.")
                null
            }
        } catch (e: Exception) {
            plugin.logger.warning("Squaremap: could not read the icon '$iconSetting' (squaremap.icon), using the " +
                "built-in icon instead: $e")
            null
        }
    }

    /** A small diamond with a dot in the middle, the same look as the BlueMap icon. */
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
