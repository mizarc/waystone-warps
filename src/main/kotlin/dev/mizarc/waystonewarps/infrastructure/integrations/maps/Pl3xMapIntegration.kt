package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import net.pl3x.map.core.Pl3xMap
import net.pl3x.map.core.image.IconImage
import net.pl3x.map.core.markers.layer.SimpleLayer
import net.pl3x.map.core.markers.marker.Marker
import net.pl3x.map.core.markers.option.Options
import net.pl3x.map.core.world.World as MapWorld
import org.bukkit.Bukkit
import org.bukkit.World
import java.awt.image.BufferedImage
import java.util.UUID
import java.util.function.Supplier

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
 * All settings live under `integrations.maps.pl3xmap` in config.yml. The shared parts (events, access filter,
 * logging, timer, custom icon) are in [WebMapIntegration].
 */
class Pl3xMapIntegration(plugin: WaystoneWarps, warpRepository: WarpRepository) :
    WebMapIntegration(plugin, warpRepository, "Pl3xMap", "pl3xmap") {

    private companion object {
        const val LAYER_KEY = "waystonewarps"

        // Key the custom icon is registered under.
        const val CUSTOM_ICON_KEY = "waystonewarps_custom"
    }

    // Settings, read once when the integration is created.
    private val iconSize = settings.iconSize

    // The custom icon image, read once; null when none is set or it could not be read.
    private val customIcon: BufferedImage? by lazy { loadCustomIcon() }

    // Worlds already reported as missing from Pl3xMap's registry, so the 30-second check warns only once.
    private val reportedMissing: MutableSet<String> = HashSet()

    /** Starts listening for waystone events and keeping the layers present. */
    override fun enable() {
        registerListener()
        // The first run is on the next tick, which is after Pl3xMap has enabled (it is a soft dependency). If its
        // worlds are not ready yet, the next run 30 seconds later finds them.
        scheduleSync { syncWorlds() }
    }

    /** Stops listening and removes our layers from Pl3xMap. */
    override fun disable() {
        cancelSync()
        unregisterListener()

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
                warn("could not set up the waystone layer for world '${world.name}': $e")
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
                info("it does not list the world '${world.name}' (it lists ${worlds.map { it.name }}), " +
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

        val layer = SimpleLayer(LAYER_KEY, Supplier { settings.markerSetLabel })
        layer.setDefaultHidden(settings.hideByDefault)
        layer.setShowControls(true)
        registry.register(LAYER_KEY, layer)

        addWorldMarkers(world) { putMarker(api, layer, it) }
        return layer
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    override fun addMarker(warp: Warp): Boolean {
        val api = pl3xmap() ?: return false
        val world = Bukkit.getWorld(warp.worldId) ?: return false
        return try {
            val layer = ensureLayer(api, world) ?: return false
            putMarker(api, layer, warp)
            true
        } catch (e: Exception) {
            warn("failed to add marker for waystone '${warp.name}': $e")
            false
        }
    }

    override fun removeMarker(warpId: UUID) {
        val api = pl3xmap() ?: return
        try {
            for (mapWorld in api.getWorldRegistry().values()) {
                val registry = mapWorld.getLayerRegistry()
                if (!registry.has(LAYER_KEY)) continue
                (registry.get(LAYER_KEY) as? SimpleLayer)?.removeMarker(warpId.toString())
            }
        } catch (e: Exception) {
            warn("failed to remove the marker of waystone $warpId: $e")
        }
    }

    /** Puts (or replaces) the waystone's icon in [layer]. */
    private fun putMarker(api: Pl3xMap, layer: SimpleLayer, warp: Warp) {
        val displayName = MapMarkerText.plainName(warp.name)
        val fill = MapMarkerText.firstColour(warp.name) ?: DEFAULT_ICON_COLOUR
        val ownerName = if (settings.showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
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
            image = { MapIcons.diamond(iconSize, fill) }
        }
        val registry = api.getIconRegistry()
        if (!registry.has(key)) registry.register(key, IconImage(key, image(), "png"))
        return key
    }
}
