package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import org.bukkit.Bukkit
import org.bukkit.World
import xyz.jpenilla.squaremap.api.BukkitAdapter
import xyz.jpenilla.squaremap.api.Key
import xyz.jpenilla.squaremap.api.Point
import xyz.jpenilla.squaremap.api.SimpleLayerProvider
import xyz.jpenilla.squaremap.api.Squaremap
import xyz.jpenilla.squaremap.api.SquaremapProvider
import xyz.jpenilla.squaremap.api.marker.Marker
import xyz.jpenilla.squaremap.api.marker.MarkerOptions
import java.awt.image.BufferedImage
import java.util.UUID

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
 * All settings live under `integrations.maps.squaremap` in config.yml. The shared parts (events, access filter,
 * logging, timer, custom icon) are in [WebMapIntegration].
 */
class SquaremapIntegration(plugin: WaystoneWarps, warpRepository: WarpRepository) :
    WebMapIntegration(plugin, warpRepository, "squaremap", "squaremap") {

    private companion object {
        val LAYER_KEY: Key = Key.of("waystonewarps")

        // Name (without the extension) the custom icon is registered under.
        const val CUSTOM_ICON_NAME = "waystonewarps_custom"
    }

    // Settings, read once when the integration is created.
    private val iconSize = settings.iconSize

    // The custom icon image, read once; null when none is set or it could not be read.
    private val customIcon: BufferedImage? by lazy { loadCustomIcon() }

    /** Starts listening for waystone events and keeping the layers present. */
    override fun enable() {
        registerListener()
        // The first run is on the next tick, which is after squaremap has enabled (it is a soft dependency).
        scheduleSync { syncWorlds() }
    }

    /** Stops listening and removes our layers from squaremap. */
    override fun disable() {
        cancelSync()
        unregisterListener()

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
                warn("could not set up the waystone layer for world '${world.name}': $e")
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

        val layer = SimpleLayerProvider.builder(settings.markerSetLabel)
            .defaultHidden(settings.hideByDefault)
            .showControls(true)
            .build()
        registry.register(LAYER_KEY, layer)

        addWorldMarkers(world) { putMarker(api, layer, it) }
        return layer
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    override fun addMarker(warp: Warp): Boolean {
        val api = squaremap() ?: return false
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
        val api = squaremap() ?: return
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
        val ownerName = if (settings.showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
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
            image = { MapIcons.diamond(iconSize, fill) }
        }
        if (!api.iconRegistry().hasEntry(key)) api.iconRegistry().register(key, image())
        return key
    }

}
