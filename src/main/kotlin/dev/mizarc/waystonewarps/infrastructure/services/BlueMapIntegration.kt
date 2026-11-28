package dev.mizarc.waystonewarps.infrastructure.services

import de.bluecolored.bluemap.api.BlueMapAPI
import de.bluecolored.bluemap.api.markers.MarkerSet
import de.bluecolored.bluemap.api.markers.POIMarker
import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.api.events.WarpCreateEvent
import dev.mizarc.waystonewarps.api.events.WarpDeleteEvent
import dev.mizarc.waystonewarps.api.events.WarpUpdateEvent
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import java.util.UUID
import java.util.function.Consumer

/**
 * Shows waystones as markers on BlueMap.
 *
 * This class is only ever created when the BlueMap plugin is installed, so it is safe for it to
 * reference BlueMap classes directly. It must never be referenced from code that runs without BlueMap.
 *
 * How it works:
 *  - When BlueMap (re)loads, every existing warp is added as a marker.
 *  - The plugin's own events keep the markers in sync afterwards:
 *      WarpCreateEvent -> add, WarpUpdateEvent -> re-add (rename, move, lock, icon, skin), WarpDeleteEvent -> remove.
 *
 * All settings live under the `bluemap:` section of config.yml.
 */
class BlueMapIntegration(
    private val plugin: WaystoneWarps,
    private val warpRepository: WarpRepository
) : Listener {

    private companion object {
        const val MARKER_SET_ID = "waystonewarps"
    }

    // Settings, read once when the integration is created.
    private val markerSetLabel = plugin.config.getString("bluemap.marker_set_label") ?: "Waystones"
    private val showOwner = plugin.config.getBoolean("bluemap.show_owner", true)
    private val iconAddress = plugin.config.getString("bluemap.icon") ?: ""
    private val iconAnchorX = plugin.config.getInt("bluemap.icon_anchor_x", 16)
    private val iconAnchorY = plugin.config.getInt("bluemap.icon_anchor_y", 16)
    private val visibleAccessLevels: Set<WarpAccess> = plugin.config.getStringList("bluemap.show_access_levels")
        .mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .toSet()

    // The live BlueMap API, or null while BlueMap is not loaded.
    @Volatile
    private var api: BlueMapAPI? = null

    // Kept as fields so the exact same instances can be unregistered later.
    private val enableListener = Consumer<BlueMapAPI> { blueMapApi -> onBlueMapEnabled(blueMapApi) }
    private val disableListener = Consumer<BlueMapAPI> { onBlueMapDisabled() }

    /** Starts listening for waystone events and for BlueMap loading/reloading. */
    fun enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        BlueMapAPI.onEnable(enableListener)
        BlueMapAPI.onDisable(disableListener)
    }

    /** Stops listening and removes our markers from BlueMap. */
    fun disable() {
        BlueMapAPI.unregisterListener(enableListener)
        BlueMapAPI.unregisterListener(disableListener)
        HandlerList.unregisterAll(this)

        val current = api
        api = null
        if (current != null) {
            try {
                for (blueMap in current.maps) {
                    blueMap.markerSets.remove(MARKER_SET_ID)
                }
            } catch (ignored: Exception) {
                // BlueMap may already be shutting down; nothing left to clean up.
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // BlueMap lifecycle
    // ---------------------------------------------------------------------------------------------

    private fun onBlueMapEnabled(blueMapApi: BlueMapAPI) {
        api = blueMapApi
        // BlueMap calls this from its own thread, but the warp repository is not thread-safe.
        runOnServerThread { addAllMarkers() }
    }

    private fun onBlueMapDisabled() {
        api = null
    }

    private fun addAllMarkers() {
        val currentApi = api ?: return
        try {
            var count = 0
            for (warp in warpRepository.getAll()) {
                if (addMarker(currentApi, warp)) count++
            }
            plugin.logger.info("BlueMap: added $count waystone marker(s).")
        } catch (e: Exception) {
            plugin.logger.warning("BlueMap: failed to add waystone markers: ${e.message}")
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Waystone events
    // ---------------------------------------------------------------------------------------------

    @EventHandler
    fun onWarpCreated(event: WarpCreateEvent) {
        val currentApi = api ?: return
        addMarker(currentApi, event.warp)
    }

    @EventHandler
    fun onWarpUpdated(event: WarpUpdateEvent) {
        val currentApi = api ?: return
        // Remove first so moves between worlds and access changes (e.g. made private) are handled.
        removeMarker(currentApi, event.newWarp.id)
        addMarker(currentApi, event.newWarp)
    }

    @EventHandler
    fun onWarpDeleted(event: WarpDeleteEvent) {
        val currentApi = api ?: return
        removeMarker(currentApi, event.warp.id)
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    /** Adds the warp to every BlueMap map of its world. Returns true if a marker was added. */
    private fun addMarker(currentApi: BlueMapAPI, warp: Warp): Boolean {
        if (warp.accessLevel !in visibleAccessLevels) return false
        val world = Bukkit.getWorld(warp.worldId) ?: return false
        val blueMapWorld = currentApi.getWorld(world).orElse(null) ?: return false

        val detail = buildDetail(warp)
        var added = false
        for (blueMap in blueMapWorld.maps) {
            val markerSet = blueMap.markerSets.getOrPut(MARKER_SET_ID) { createMarkerSet() }
            markerSet.put(warp.id.toString(), buildMarker(warp, detail))
            added = true
        }
        return added
    }

    private fun removeMarker(currentApi: BlueMapAPI, warpId: UUID) {
        for (blueMap in currentApi.maps) {
            blueMap.markerSets[MARKER_SET_ID]?.remove(warpId.toString())
        }
    }

    private fun createMarkerSet(): MarkerSet {
        return MarkerSet.builder()
            .label(markerSetLabel)
            .toggleable(true)
            .defaultHidden(false)
            .build()
    }

    private fun buildMarker(warp: Warp, detail: String): POIMarker {
        // Same height as the hologram, centred on the block. BlueMap escapes the label itself.
        //
        // maxDistance = Double.MAX_VALUE turns off BlueMap's distance-based fading entirely. With the
        // default (10,000,000) the web app fades markers by their distance to the camera plane, and in
        // flat/2D views that distance can come out negative (the camera sits "below" the marker's
        // height), which hides the marker. MAX_VALUE makes the web app skip that calculation.
        val builder = POIMarker.builder()
            .label(warp.name)
            .position(warp.position.x + 0.5, warp.position.y + 1.5, warp.position.z + 0.5)
            .maxDistance(Double.MAX_VALUE)
            .detail(detail)

        if (iconAddress.isNotBlank()) {
            builder.icon(iconAddress, iconAnchorX, iconAnchorY)
        }
        return builder.build()
    }

    /** The popup shown when clicking a marker. This is HTML, so user-controlled text must be escaped. */
    private fun buildDetail(warp: Warp): String {
        val html = StringBuilder()
        html.append("<div><b>").append(escapeHtml(warp.name)).append("</b>")
        if (showOwner) {
            val ownerName = Bukkit.getOfflinePlayer(warp.playerId).name
            if (ownerName != null) {
                html.append("<br>Owner: ").append(escapeHtml(ownerName))
            }
        }
        html.append("<br>X: ${warp.position.x}  Y: ${warp.position.y}  Z: ${warp.position.z}")
        html.append("</div>")
        return html.toString()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun runOnServerThread(task: () -> Unit) {
        if (Bukkit.isPrimaryThread()) {
            task()
            return
        }
        if (!plugin.isEnabled) return
        try {
            Bukkit.getScheduler().runTask(plugin, Runnable { task() })
        } catch (ignored: Exception) {
            // Plugin is shutting down.
        }
    }
}
