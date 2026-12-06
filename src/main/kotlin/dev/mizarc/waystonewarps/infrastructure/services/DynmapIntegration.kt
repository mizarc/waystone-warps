package dev.mizarc.waystonewarps.infrastructure.services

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
import org.dynmap.DynmapCommonAPI
import org.dynmap.DynmapCommonAPIListener
import org.dynmap.markers.MarkerAPI
import org.dynmap.markers.MarkerIcon
import org.dynmap.markers.MarkerSet
import java.util.UUID

/**
 * Shows waystones as markers on Dynmap.
 *
 * This class is only ever created when the Dynmap plugin is installed, so it is safe for it to reference Dynmap
 * classes directly. It must never be referenced from code that runs without Dynmap.
 *
 * How it works (the same as [BlueMapIntegration]):
 *  - When Dynmap (re)loads, every existing warp is added as a marker.
 *  - The plugin's own events keep the markers in sync afterwards:
 *      WarpCreateEvent -> add, WarpUpdateEvent -> re-add (rename, move, lock, icon, skin), WarpDeleteEvent -> remove.
 *
 * The marker set is not persistent: Dynmap does not save it, and it is rebuilt from the waystones every time Dynmap
 * starts, so a waystone deleted while Dynmap was off can never leave a marker behind.
 *
 * All settings live under the `dynmap:` section of config.yml.
 */
class DynmapIntegration(
    private val plugin: WaystoneWarps,
    private val warpRepository: WarpRepository
) : Listener {

    private companion object {
        const val MARKER_SET_ID = "waystonewarps"

        // Dynmap's built-in diamond icon, the closest to the small diamond used on BlueMap.
        const val DEFAULT_ICON_ID = "diamond"
    }

    // Settings, read once when the integration is created.
    private val markerSetLabel = plugin.config.getString("dynmap.marker_set_label") ?: "Waystones"
    private val showOwner = plugin.config.getBoolean("dynmap.show_owner", true)
    private val iconId = plugin.config.getString("dynmap.icon")?.trim()?.ifEmpty { null } ?: DEFAULT_ICON_ID
    private val minZoom = plugin.config.getInt("dynmap.min_zoom", -1).coerceIn(-1, 20)
    private val hideByDefault = plugin.config.getBoolean("dynmap.hide_by_default", false)
    private val visibleAccessLevels: Set<WarpAccess> = plugin.config.getStringList("dynmap.show_access_levels")
        .mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .toSet()

    // Icon ids we already warned about, so the console isn't spammed. Only touched on the server thread.
    private var warnedIcon = false

    // The live Dynmap API, or null while Dynmap is not loaded.
    @Volatile
    private var api: DynmapCommonAPI? = null

    // Kept as a field so the exact same instance can be unregistered later.
    private val apiListener = object : DynmapCommonAPIListener() {
        override fun apiEnabled(dynmapApi: DynmapCommonAPI) {
            onDynmapEnabled(dynmapApi)
        }

        override fun apiDisabled(dynmapApi: DynmapCommonAPI) {
            onDynmapDisabled()
        }
    }

    /** Starts listening for waystone events and for Dynmap loading/reloading. */
    fun enable() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        // Calls apiEnabled straight away when Dynmap is already up.
        DynmapCommonAPIListener.register(apiListener)
    }

    /** Stops listening and removes our markers from Dynmap. */
    fun disable() {
        DynmapCommonAPIListener.unregister(apiListener)
        HandlerList.unregisterAll(this)

        val current = api
        api = null
        if (current != null) {
            try {
                current.getMarkerAPI()?.getMarkerSet(MARKER_SET_ID)?.deleteMarkerSet()
            } catch (ignored: Exception) {
                // Dynmap may already be shutting down; nothing left to clean up.
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Dynmap lifecycle
    // ---------------------------------------------------------------------------------------------

    private fun onDynmapEnabled(dynmapApi: DynmapCommonAPI) {
        api = dynmapApi
        // Dynmap may call this from its own thread, but the warp repository is not thread-safe.
        runOnServerThread { addAllMarkers() }
    }

    private fun onDynmapDisabled() {
        api = null
    }

    private fun addAllMarkers() {
        val currentApi = api ?: return
        val markerApi = currentApi.getMarkerAPI()
        if (markerApi == null) {
            plugin.logger.warning("Dynmap: its marker API is not available (is markers disabled in Dynmap's " +
                "configuration.txt?), so waystones will not be shown.")
            return
        }
        warnedIcon = false

        // Start from an empty set, so nothing from an earlier run or reload can be left over.
        markerApi.getMarkerSet(MARKER_SET_ID)?.deleteMarkerSet()
        if (createMarkerSet(markerApi) == null) {
            plugin.logger.warning("Dynmap: the waystone marker layer could not be created, so waystones will " +
                "not be shown.")
            return
        }

        val warps = warpRepository.getAll()
        val hiddenByAccess = warps.count { it.accessLevel !in visibleAccessLevels }
        var added = 0
        for (warp in warps) {
            try {
                if (addMarker(markerApi, warp)) added++
            } catch (e: Exception) {
                plugin.logger.warning("Dynmap: failed to add marker for waystone '${warp.name}': $e")
            }
        }
        plugin.logger.info("Dynmap: added markers for $added of ${warps.size} waystone(s) " +
            "($hiddenByAccess hidden by dynmap.show_access_levels).")
    }

    // ---------------------------------------------------------------------------------------------
    // Waystone events
    // ---------------------------------------------------------------------------------------------

    @EventHandler
    fun onWarpCreated(event: WarpCreateEvent) {
        val markerApi = api?.getMarkerAPI() ?: return
        addMarker(markerApi, event.warp)
    }

    @EventHandler
    fun onWarpUpdated(event: WarpUpdateEvent) {
        val markerApi = api?.getMarkerAPI() ?: return
        // Remove first so moves between worlds and access changes (e.g. made private) are handled.
        removeMarker(markerApi, event.newWarp.id)
        addMarker(markerApi, event.newWarp)
    }

    @EventHandler
    fun onWarpDeleted(event: WarpDeleteEvent) {
        val markerApi = api?.getMarkerAPI() ?: return
        removeMarker(markerApi, event.warp.id)
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    private fun createMarkerSet(markerApi: MarkerAPI): MarkerSet? {
        // Not persistent: see the class comment.
        val set = markerApi.createMarkerSet(MARKER_SET_ID, markerSetLabel, null, false) ?: return null
        set.setHideByDefault(hideByDefault)
        set.setMinZoom(minZoom)
        return set
    }

    /** Adds the warp to the waystone layer. Returns true if a marker was added. */
    private fun addMarker(markerApi: MarkerAPI, warp: Warp): Boolean {
        if (warp.accessLevel !in visibleAccessLevels) return false
        val world = Bukkit.getWorld(warp.worldId) ?: return false
        // The layer is missing when Dynmap's marker data was reset behind our back; make it again.
        val set = markerApi.getMarkerSet(MARKER_SET_ID) ?: createMarkerSet(markerApi) ?: return false

        val displayName = MapMarkerText.plainName(warp.name)
        // Same height as the hologram, centred on the block. Dynmap's world id is the Bukkit world name.
        val marker = set.createMarker(
            warp.id.toString(), displayName, false, world.name,
            warp.position.x + 0.5, warp.position.y + 1.5, warp.position.z + 0.5,
            findIcon(markerApi), false
        ) ?: return false
        marker.setDescription(buildDetail(warp, displayName))
        return true
    }

    private fun removeMarker(markerApi: MarkerAPI, warpId: UUID) {
        markerApi.getMarkerSet(MARKER_SET_ID)?.findMarker(warpId.toString())?.deleteMarker()
    }

    /** The configured icon, or the diamond when that id does not exist (warned about once). */
    private fun findIcon(markerApi: MarkerAPI): MarkerIcon? {
        markerApi.getMarkerIcon(iconId)?.let { return it }
        if (!warnedIcon) {
            warnedIcon = true
            plugin.logger.warning("Dynmap: there is no marker icon called '$iconId' (dynmap.icon), using " +
                "'$DEFAULT_ICON_ID' instead.")
        }
        return markerApi.getMarkerIcon(DEFAULT_ICON_ID) ?: markerApi.getMarkerIcon(MarkerIcon.DEFAULT)
    }

    /** The popup shown when clicking a marker. This is HTML; [MapMarkerText] escapes the names in it. */
    private fun buildDetail(warp: Warp, displayName: String): String {
        val ownerName = if (showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
        return MapMarkerText.popupHtml(displayName, ownerName, warp.position.x, warp.position.y, warp.position.z)
    }

    private fun runOnServerThread(task: () -> Unit) {
        if (Bukkit.isPrimaryThread()) {
            task()
            return
        }
        if (!plugin.isEnabled) return
        try {
            Bukkit.getGlobalRegionScheduler().execute(plugin, Runnable { task() })
        } catch (ignored: Exception) {
            // Plugin is shutting down.
        }
    }
}
