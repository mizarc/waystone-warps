package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import org.bukkit.Bukkit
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
 * All settings live under `integrations.maps.dynmap` in config.yml. The shared parts (events, access filter, logging)
 * are in [WebMapIntegration].
 */
class DynmapIntegration(plugin: WaystoneWarps, warpRepository: WarpRepository) :
    WebMapIntegration(plugin, warpRepository, "Dynmap", "dynmap") {

    private companion object {
        const val MARKER_SET_ID = "waystonewarps"

        // Dynmap's built-in diamond icon, the closest to the small diamond used on BlueMap.
        const val DEFAULT_ICON_ID = "diamond"
    }

    // Settings, read once when the integration is created.
    private val iconId = settings.iconSetting.ifEmpty { DEFAULT_ICON_ID }
    private val minZoom = values.getInt("min_zoom", -1).coerceIn(-1, 20)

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
    override fun enable() {
        registerListener()
        // Calls apiEnabled straight away when Dynmap is already up.
        DynmapCommonAPIListener.register(apiListener)
    }

    /** Stops listening and removes our markers from Dynmap. */
    override fun disable() {
        DynmapCommonAPIListener.unregister(apiListener)
        unregisterListener()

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
        runOnServerThread { rebuildAll() }
    }

    private fun onDynmapDisabled() {
        api = null
    }

    private fun rebuildAll() {
        val currentApi = api ?: return
        val markerApi = currentApi.getMarkerAPI()
        if (markerApi == null) {
            warn("its marker API is not available (is markers disabled in Dynmap's " +
                "configuration.txt?), so waystones will not be shown.")
            return
        }
        warnedIcon = false

        // Start from an empty set, so nothing from an earlier run or reload can be left over.
        markerApi.getMarkerSet(MARKER_SET_ID)?.deleteMarkerSet()
        if (createMarkerSet(markerApi) == null) {
            warn("the waystone marker layer could not be created, so waystones will not be shown.")
            return
        }

        addAllMarkers(warpRepository.getAll()) { addMarker(markerApi, it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    private fun createMarkerSet(markerApi: MarkerAPI): MarkerSet? {
        // Not persistent: see the class comment.
        val set = markerApi.createMarkerSet(MARKER_SET_ID, settings.markerSetLabel, null, false) ?: return null
        set.setHideByDefault(settings.hideByDefault)
        set.setMinZoom(minZoom)
        return set
    }

    override fun addMarker(warp: Warp): Boolean {
        val markerApi = api?.getMarkerAPI() ?: return false
        return addMarker(markerApi, warp)
    }

    override fun removeMarker(warpId: UUID) {
        val markerApi = api?.getMarkerAPI() ?: return
        markerApi.getMarkerSet(MARKER_SET_ID)?.findMarker(warpId.toString())?.deleteMarker()
    }

    /** Adds the warp to the waystone layer. Returns true if a marker was added. */
    private fun addMarker(markerApi: MarkerAPI, warp: Warp): Boolean {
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

    /** The configured icon, or the diamond when that id does not exist (warned about once). */
    private fun findIcon(markerApi: MarkerAPI): MarkerIcon? {
        markerApi.getMarkerIcon(iconId)?.let { return it }
        if (!warnedIcon) {
            warnedIcon = true
            warn("there is no marker icon called '$iconId' ($configPath.icon), using '$DEFAULT_ICON_ID' instead.")
        }
        return markerApi.getMarkerIcon(DEFAULT_ICON_ID) ?: markerApi.getMarkerIcon(MarkerIcon.DEFAULT)
    }

    /** The popup shown when clicking a marker. This is HTML; [MapMarkerText] escapes the names in it. */
    private fun buildDetail(warp: Warp, displayName: String): String {
        val ownerName = if (settings.showOwner) Bukkit.getOfflinePlayer(warp.playerId).name else null
        return MapMarkerText.popupHtml(displayName, ownerName, warp.position.x, warp.position.y, warp.position.z)
    }
}
