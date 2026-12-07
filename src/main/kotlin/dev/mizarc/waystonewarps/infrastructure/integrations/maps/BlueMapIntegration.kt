package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import de.bluecolored.bluemap.api.BlueMapAPI
import de.bluecolored.bluemap.api.BlueMapMap
import de.bluecolored.bluemap.api.BlueMapWorld
import de.bluecolored.bluemap.api.markers.MarkerSet
import de.bluecolored.bluemap.api.markers.POIMarker
import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import org.bukkit.Bukkit
import org.bukkit.World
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
 * All settings live under `integrations.maps.bluemap` in config.yml. The shared parts (events, access filter,
 * logging) are in [WebMapIntegration].
 */
class BlueMapIntegration(plugin: WaystoneWarps, warpRepository: WarpRepository) :
    WebMapIntegration(plugin, warpRepository, "BlueMap", "bluemap") {

    private companion object {
        const val MARKER_SET_ID = "waystonewarps"

        // BlueMap's web app uses a 75 degree field of view, so in the flat view the visible map height is
        // 2 * tan(37.5 deg) = ~1.5346 times the camera distance. Used to turn "blocks on screen" into a distance.
        const val VIEW_HEIGHT_PER_DISTANCE = 1.5346

        // Fixed width of the popup, in em. Wide enough for the longest owner line ("   by " plus a 16 character
        // username at 80%) and the widest coordinates ("X: -25000  Y: 380  Z: -25000" at 50%), so neither ever
        // wraps. The waystone name wraps at spaces only when it would be wider than this.
        const val POPUP_WIDTH_EM = 10
    }

    /** An icon image plus the pixel inside it that sits on the waystone. */
    private class IconSpec(val address: String, val anchorX: Int, val anchorY: Int)

    // Settings, read once when the integration is created.
    private val iconSetting = settings.iconSetting
    private val iconSize = settings.iconSize
    private val iconAnchorX = values.getInt("icon_anchor_x", 16)
    private val iconAnchorY = values.getInt("icon_anchor_y", 16)

    // Markers are fully hidden once roughly this many blocks of map height are visible, and start fading
    // out at half of that. 0 (or less) disables hiding entirely.
    private val maxMarkerDistance: Double = values.getInt("hide_when_zoomed_out_blocks", 5000)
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
    override fun enable() {
        registerListener()
        BlueMapAPI.onEnable(enableListener)
        BlueMapAPI.onDisable(disableListener)
    }

    /** Stops listening and removes our markers from BlueMap. */
    override fun disable() {
        BlueMapAPI.unregisterListener(enableListener)
        BlueMapAPI.unregisterListener(disableListener)
        unregisterListener()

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
        runOnServerThread { rebuildAll() }
    }

    private fun onBlueMapDisabled() {
        api = null
    }

    private fun rebuildAll() {
        val currentApi = api ?: return
        warnedWorlds.clear()
        iconSpecs.clear()

        info("API ready. Maps: ${currentApi.maps.map { it.id }}, worlds: ${currentApi.worlds.map { it.id }}")
        addAllMarkers(warpRepository.getAll()) { addMarker(currentApi, it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Marker helpers
    // ---------------------------------------------------------------------------------------------

    override fun addMarker(warp: Warp): Boolean {
        val currentApi = api ?: return false
        return addMarker(currentApi, warp)
    }

    override fun removeMarker(warpId: UUID) {
        val currentApi = api ?: return
        removeMarker(currentApi, warpId)
    }

    /** Adds the warp to every BlueMap map of its world. Returns true if a marker was added. */
    private fun addMarker(currentApi: BlueMapAPI, warp: Warp): Boolean {
        val world = Bukkit.getWorld(warp.worldId) ?: return false
        val blueMapWorld = findBlueMapWorld(currentApi, world)
        if (blueMapWorld == null) {
            if (warnedWorlds.add(world.uid)) {
                warn("no BlueMap world matches server world '${world.name}', so its " +
                    "waystones will not be shown. BlueMap's worlds: ${currentApi.worlds.map { it.id }}")
            }
            return false
        }

        val displayName = MapMarkerText.plainName(warp.name)
        val colour = MapMarkerText.firstColour(warp.name)
        val detail = buildDetail(warp, displayName)
        var added = false
        for (blueMap in blueMapWorld.maps) {
            val markerSet = blueMap.markerSets.getOrPut(MARKER_SET_ID) { createMarkerSet() }
            markerSet.put(warp.id.toString(), buildMarker(warp, displayName, detail, getIcon(blueMap, colour)))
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
            .label(settings.markerSetLabel)
            .toggleable(true)
            .defaultHidden(false)
            .build()
    }

    private fun buildMarker(warp: Warp, displayName: String, detail: String, icon: IconSpec?): POIMarker {
        // Same height as the hologram, centred on the block. BlueMap escapes the label itself.
        // maxDistance makes the web app fade the marker out as the camera moves away (zooming out).
        // sorting is the x coordinate, so with the default (unrotated) view a marker is stacked above the markers
        // north of it, and so never covers the info box of one that is further up the screen.
        val builder = POIMarker.builder()
            .label(displayName)
            .position(warp.position.x + 0.5, warp.position.y + 1.5, warp.position.z + 0.5)
            .maxDistance(maxMarkerDistance)
            .sorting(warp.position.x)
            .detail(detail)

        if (icon != null) {
            builder.icon(icon.address, icon.anchorX, icon.anchorY)
        }
        return builder.build()
    }

    // ---------------------------------------------------------------------------------------------
    // Icon
    // ---------------------------------------------------------------------------------------------

    private fun getIcon(blueMap: BlueMapMap, colour: Int?): IconSpec? {
        val fill = colour ?: DEFAULT_ICON_COLOUR
        val cacheKey = "${blueMap.id}|$fill"
        if (iconSpecs.containsKey(cacheKey)) return iconSpecs[cacheKey]
        val icon = createIcon(blueMap, fill)
        iconSpecs[cacheKey] = icon
        return icon
    }

    /**
     * icon = ""               -> small built-in icon, coloured to match the waystone name, written into the
     *                             map's asset storage
     * icon = "default"        -> BlueMap's own (large) pin
     * anything else            -> used as the image address (all under `integrations.maps.bluemap`)
     */
    private fun createIcon(blueMap: BlueMapMap, fill: Int): IconSpec? {
        if (iconSetting.equals("default", ignoreCase = true)) return null
        if (iconSetting.isNotBlank()) return IconSpec(iconSetting, iconAnchorX, iconAnchorY)

        return try {
            // Size and colour are part of the file name so changes are not hidden by browser caching.
            val fileName = "waystonewarps-icon-$iconSize-${"%06x".format(fill)}.svg"
            blueMap.assetStorage.writeAsset(fileName).use { out ->
                out.write(buildIconSvg(fill).toByteArray(Charsets.UTF_8))
            }
            IconSpec(blueMap.assetStorage.getAssetUrl(fileName), iconSize / 2, iconSize / 2)
        } catch (e: Exception) {
            warn("could not write the waystone icon for map '${blueMap.id}', using BlueMap's default pin instead: $e")
            null
        }
    }

    /** A small diamond with a dot in the middle, anchored at its centre. */
    private fun buildIconSvg(fill: Int): String {
        val red = (fill shr 16) and 0xFF
        val green = (fill shr 8) and 0xFF
        val blue = fill and 0xFF
        // Dark fills get a white outline and dot so the icon stays visible
        val isDark = (0.299 * red + 0.587 * green + 0.114 * blue) < 90
        val line = if (isDark) "#ffffff" else "#10243a"
        return """<svg xmlns="http://www.w3.org/2000/svg" width="$iconSize" height="$iconSize" viewBox="0 0 24 24">""" +
            """<path d="M12 1.5 L22.5 12 L12 22.5 L1.5 12 Z" fill="#${"%06x".format(fill)}" stroke="$line" stroke-width="2" stroke-linejoin="round"/>""" +
            """<circle cx="12" cy="12" r="3" fill="$line"/>""" +
            """</svg>"""
    }

    // ---------------------------------------------------------------------------------------------
    // Popup
    // ---------------------------------------------------------------------------------------------

    /**
     * The popup shown when clicking a marker. This is HTML, so user-controlled text must be escaped.
     *
     * Layout: the name in bold at normal size, the owner on its own line indented and at 80%, and the
     * coordinates at 50%, centred on a single line after a blank 50% line. The box has a fixed width so it doesn't change size between waystones.
     */
    private fun buildDetail(warp: Warp, displayName: String): String {
        val html = StringBuilder()
        html.append("<div style=\"width:${POPUP_WIDTH_EM}em;line-height:1.3\">")
        html.append("<div style=\"font-weight:bold;overflow-wrap:break-word\">")
            .append(MapMarkerText.escapeHtml(displayName)).append("</div>")
        if (settings.showOwner) {
            val ownerName = Bukkit.getOfflinePlayer(warp.playerId).name
            if (ownerName != null) {
                html.append("<div style=\"font-size:80%;white-space:nowrap\">&nbsp;&nbsp;&nbsp;by ")
                    .append(MapMarkerText.escapeHtml(ownerName)).append("</div>")
            }
        }
        // A blank line at the same 50% size separates the coordinates from the name and owner
        html.append("<div style=\"font-size:50%\">&nbsp;</div>")
        html.append("<div style=\"font-size:50%;white-space:nowrap;text-align:center\">")
            .append("X: ${warp.position.x}  Y: ${warp.position.y}  Z: ${warp.position.z}")
            .append("</div>")
        html.append("</div>")
        return html.toString()
    }
}
