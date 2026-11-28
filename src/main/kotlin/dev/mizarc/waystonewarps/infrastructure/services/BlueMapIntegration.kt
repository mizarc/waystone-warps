package dev.mizarc.waystonewarps.infrastructure.services

import de.bluecolored.bluemap.api.BlueMapAPI
import de.bluecolored.bluemap.api.BlueMapMap
import de.bluecolored.bluemap.api.BlueMapWorld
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
import org.bukkit.World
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

        // BlueMap's web app uses a 75 degree field of view, so in the flat view the visible map height is
        // 2 * tan(37.5 deg) = ~1.5346 times the camera distance. Used to turn "blocks on screen" into a distance.
        const val VIEW_HEIGHT_PER_DISTANCE = 1.5346
    }

    /** An icon image plus the pixel inside it that sits on the waystone. */
    private class IconSpec(val address: String, val anchorX: Int, val anchorY: Int)

    // Settings, read once when the integration is created.
    private val markerSetLabel = plugin.config.getString("bluemap.marker_set_label") ?: "Waystones"
    private val showOwner = plugin.config.getBoolean("bluemap.show_owner", true)
    private val iconSetting = plugin.config.getString("bluemap.icon") ?: ""
    private val iconSize = plugin.config.getInt("bluemap.icon_size", 20).coerceIn(8, 64)
    private val iconAnchorX = plugin.config.getInt("bluemap.icon_anchor_x", 16)
    private val iconAnchorY = plugin.config.getInt("bluemap.icon_anchor_y", 16)
    private val visibleAccessLevels: Set<WarpAccess> = plugin.config.getStringList("bluemap.show_access_levels")
        .mapNotNull { name -> WarpAccess.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .toSet()

    // Markers are fully hidden once roughly this many blocks of map height are visible, and start fading
    // out at half of that. 0 (or less) disables hiding entirely.
    private val maxMarkerDistance: Double = plugin.config.getInt("bluemap.hide_when_zoomed_out_blocks", 5000)
        .let { blocks -> if (blocks > 0) blocks / VIEW_HEIGHT_PER_DISTANCE else Double.MAX_VALUE }

    // Icon per BlueMap map id (null = use BlueMap's default pin). Only touched on the server thread.
    private val iconSpecs = mutableMapOf<String, IconSpec?>()

    // Worlds we already warned about, so the console isn't spammed. Only touched on the server thread.
    private val warnedWorlds = mutableSetOf<UUID>()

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
        warnedWorlds.clear()
        iconSpecs.clear()

        plugin.logger.info("BlueMap: API ready. Maps: ${currentApi.maps.map { it.id }}, " +
            "worlds: ${currentApi.worlds.map { it.id }}")

        val warps = warpRepository.getAll()
        val hiddenByAccess = warps.count { it.accessLevel !in visibleAccessLevels }
        var added = 0
        for (warp in warps) {
            try {
                if (addMarker(currentApi, warp)) added++
            } catch (e: Exception) {
                plugin.logger.warning("BlueMap: failed to add marker for waystone '${warp.name}': $e")
            }
        }
        plugin.logger.info("BlueMap: added markers for $added of ${warps.size} waystone(s) " +
            "($hiddenByAccess hidden by bluemap.show_access_levels).")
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
        val blueMapWorld = findBlueMapWorld(currentApi, world)
        if (blueMapWorld == null) {
            if (warnedWorlds.add(world.uid)) {
                plugin.logger.warning("BlueMap: no BlueMap world matches server world '${world.name}', so its " +
                    "waystones will not be shown. BlueMap's worlds: ${currentApi.worlds.map { it.id }}")
            }
            return false
        }

        val detail = buildDetail(warp)
        var added = false
        for (blueMap in blueMapWorld.maps) {
            val markerSet = blueMap.markerSets.getOrPut(MARKER_SET_ID) { createMarkerSet() }
            markerSet.put(warp.id.toString(), buildMarker(warp, detail, getIcon(blueMap)))
            added = true
        }
        return added
    }

    /**
     * Finds the BlueMap world for a server world. BlueMap's own matching (by world folder + dimension)
     * is tried first. If it fails, fall back to matching by dimension and world name, e.g. the server
     * world "world_nether" and the BlueMap world "world_nether#minecraft:the_nether".
     */
    private fun findBlueMapWorld(currentApi: BlueMapAPI, world: World): BlueMapWorld? {
        currentApi.getWorld(world).orElse(null)?.let { return it }

        val dimension = when (world.environment) {
            World.Environment.NORMAL -> "minecraft:overworld"
            World.Environment.NETHER -> "minecraft:the_nether"
            World.Environment.THE_END -> "minecraft:the_end"
            else -> return null
        }
        val matches = currentApi.worlds.filter { candidate ->
            candidate.id.endsWith("#$dimension") &&
                candidate.id.substringBefore('#').split('/', '\\').contains(world.name)
        }
        return matches.singleOrNull()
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

    private fun buildMarker(warp: Warp, detail: String, icon: IconSpec?): POIMarker {
        // Same height as the hologram, centred on the block. BlueMap escapes the label itself.
        // maxDistance makes the web app fade the marker out as the camera moves away (zooming out).
        val builder = POIMarker.builder()
            .label(warp.name)
            .position(warp.position.x + 0.5, warp.position.y + 1.5, warp.position.z + 0.5)
            .maxDistance(maxMarkerDistance)
            .detail(detail)

        if (icon != null) {
            builder.icon(icon.address, icon.anchorX, icon.anchorY)
        }
        return builder.build()
    }

    // ---------------------------------------------------------------------------------------------
    // Icon
    // ---------------------------------------------------------------------------------------------

    private fun getIcon(blueMap: BlueMapMap): IconSpec? {
        if (iconSpecs.containsKey(blueMap.id)) return iconSpecs[blueMap.id]
        val icon = createIcon(blueMap)
        iconSpecs[blueMap.id] = icon
        return icon
    }

    /**
     * bluemap.icon = ""        -> small built-in icon, written into the map's asset storage
     * bluemap.icon = "default" -> BlueMap's own (large) pin
     * anything else            -> used as the image address
     */
    private fun createIcon(blueMap: BlueMapMap): IconSpec? {
        if (iconSetting.equals("default", ignoreCase = true)) return null
        if (iconSetting.isNotBlank()) return IconSpec(iconSetting, iconAnchorX, iconAnchorY)

        return try {
            // The size is part of the file name so changing icon_size is not hidden by browser caching.
            val fileName = "waystonewarps-icon-$iconSize.svg"
            blueMap.assetStorage.writeAsset(fileName).use { out ->
                out.write(buildIconSvg().toByteArray(Charsets.UTF_8))
            }
            IconSpec(blueMap.assetStorage.getAssetUrl(fileName), iconSize / 2, iconSize / 2)
        } catch (e: Exception) {
            plugin.logger.warning("BlueMap: could not write the waystone icon for map '${blueMap.id}', " +
                "using BlueMap's default pin instead: $e")
            null
        }
    }

    /** A small diamond with a dot in the middle, anchored at its centre. */
    private fun buildIconSvg(): String {
        return """<svg xmlns="http://www.w3.org/2000/svg" width="$iconSize" height="$iconSize" viewBox="0 0 24 24">""" +
            """<path d="M12 1.5 L22.5 12 L12 22.5 L1.5 12 Z" fill="#8fd3ff" stroke="#10243a" stroke-width="2" stroke-linejoin="round"/>""" +
            """<circle cx="12" cy="12" r="3" fill="#10243a"/>""" +
            """</svg>"""
    }

    // ---------------------------------------------------------------------------------------------
    // Popup + threading
    // ---------------------------------------------------------------------------------------------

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
