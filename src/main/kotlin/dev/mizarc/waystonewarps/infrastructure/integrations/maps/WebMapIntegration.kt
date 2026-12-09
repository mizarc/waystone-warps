package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.api.events.WarpCreateEvent
import dev.mizarc.waystonewarps.api.events.WarpDeleteEvent
import dev.mizarc.waystonewarps.api.events.WarpUpdateEvent
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.integrations.ConfigValueSource
import dev.mizarc.waystonewarps.infrastructure.integrations.PluginIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.ValueSource
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import java.awt.image.BufferedImage
import java.io.File
import java.util.UUID
import java.util.function.Consumer
import javax.imageio.ImageIO

/**
 * What every web map integration has in common: the shared options ([settings]), the one rule for which waystones
 * get a marker ([MapMarkerPolicy]), the listener for the waystone events, the hop to the server thread, the log
 * lines, the custom-icon file reader and the optional "is our layer still there" timer. A concrete map only says how
 * to talk to its own API.
 *
 * Like every integration, a subclass is only created when its map plugin is installed, so it may use that plugin's
 * classes directly and must never be referenced from code that runs without it.
 *
 * **Adding a map** is: one class extending this one (settings come free; implement [enable], [disable], [addMarker]
 * and [removeMarker]); one `IntegrationEntry` line in `IntegrationRegistry`; one `integrations.maps.<key>` block in
 * config.yml (the keys in [MapSettings.COMMON_KEYS] plus its own) and the matching `ConfigDefaultsTest` case; the
 * plugin's name in `softdepend` in plugin.yml; the dependency line in build.gradle.kts; and the key in the map list of
 * `ConfigValidator` (it is pure and cannot ask this class).
 *
 * The waystone events keep the markers in step: created -> [addMarker], updated -> [removeMarker] then [addMarker]
 * (so moves between worlds and access changes such as making a waystone private are handled), deleted ->
 * [removeMarker]. [addMarker] is only called for waystones the policy allows. Both must do nothing while the map
 * plugin's API is not available.
 *
 * What fills a map when it (re)loads differs per map, so that stays in the subclass: BlueMap and Dynmap have a "map
 * enabled" callback (use [addAllMarkers]), squaremap and Pl3xMap have none and use a timer ([scheduleSync]) plus
 * [addWorldMarkers] for each layer they have to make again.
 */
abstract class WebMapIntegration(
    protected val plugin: WaystoneWarps,
    protected val warpRepository: WarpRepository,
    /** How the console names the map (`BlueMap`). */
    private val mapName: String,
    /** The map's key under `integrations.maps` (`bluemap`). */
    mapKey: String
) : PluginIntegration, Listener {

    /** The config path of this map's section. Used in console messages that name an option. */
    protected val configPath = "integrations.maps.$mapKey"

    /** This map's section, for options only this map has. */
    protected val values: ValueSource = ConfigValueSource(plugin.config, configPath)

    /** The options every map shares, read once when the integration is created. */
    protected val settings: MapSettings = MapSettings.read(values)

    private var syncTask: ScheduledTask? = null

    // ---------------------------------------------------------------------------------------------
    // What a map implements
    // ---------------------------------------------------------------------------------------------

    /** Puts the waystone on the map. Returns true if a marker was added. Only called when the policy allows it. */
    protected abstract fun addMarker(warp: Warp): Boolean

    /** Takes the waystone off every layer of the map it may be on. */
    protected abstract fun removeMarker(warpId: UUID)

    // ---------------------------------------------------------------------------------------------
    // Waystone events
    // ---------------------------------------------------------------------------------------------

    @EventHandler
    fun onWarpCreated(event: WarpCreateEvent) {
        applyChange(MapMarkerPlan.created(event.warp, settings))
    }

    @EventHandler
    fun onWarpUpdated(event: WarpUpdateEvent) {
        // Remove first so moves between worlds and access changes (e.g. made private) are handled.
        applyChange(MapMarkerPlan.updated(event.newWarp, settings))
    }

    @EventHandler
    fun onWarpDeleted(event: WarpDeleteEvent) {
        applyChange(MapMarkerPlan.deleted(event.warp))
    }

    private fun applyChange(change: MapMarkerPlan.Change) {
        change.remove?.let { removeMarker(it) }
        change.add?.let { addMarker(it) }
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers for subclasses
    // ---------------------------------------------------------------------------------------------

    /** Whether the waystone gets a marker under the `show_access_levels` option. */
    protected fun shouldShow(warp: Warp): Boolean = MapMarkerPolicy.shouldShow(warp, settings)

    protected fun registerListener() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
    }

    protected fun unregisterListener() {
        HandlerList.unregisterAll(this)
    }

    protected fun info(message: String) {
        plugin.logger.info("$mapName: $message")
    }

    protected fun warn(message: String) {
        plugin.logger.warning("$mapName: $message")
    }

    /** Runs [task] on the server thread now, or on the global region thread when called from another thread. */
    protected fun runOnServerThread(task: () -> Unit) {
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

    /** Adds every waystone with [add] (one that throws is logged and skipped) and logs how many got a marker. */
    protected fun addAllMarkers(warps: Collection<Warp>, add: (Warp) -> Boolean) {
        val plan = MapMarkerPlan.reload(warps, settings)
        val hiddenByAccess = plan.hidden
        var added = 0
        for (warp in plan.show) {
            try {
                if (add(warp)) added++
            } catch (e: Exception) {
                warn("failed to add marker for waystone '${warp.name}': $e")
            }
        }
        info("added markers for $added of ${warps.size} waystone(s) ($hiddenByAccess hidden by $configPath.show_access_levels).")
    }

    /** Adds the waystones of [world] that the policy allows with [add] and logs how many were added. */
    protected fun addWorldMarkers(world: World, add: (Warp) -> Unit) {
        var added = 0
        for (warp in MapMarkerPlan.forWorld(warpRepository.getAll(), world.uid, settings)) {
            try {
                add(warp)
                added++
            } catch (e: Exception) {
                warn("failed to add marker for waystone '${warp.name}': $e")
            }
        }
        info("added markers for $added waystone(s) in world '${world.name}'.")
    }

    /**
     * Runs [task] on the global thread every [SYNC_TICKS] ticks, the first time on the next tick (after the map plugin
     * has enabled, since it is a soft dependency). For maps that have no "I (re)loaded" event.
     */
    protected fun scheduleSync(task: () -> Unit) {
        syncTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, Consumer { task() }, 1L, SYNC_TICKS)
    }

    protected fun cancelSync() {
        syncTask?.cancel()
        syncTask = null
    }

    /**
     * The image named by the `icon` option (a PNG file inside the plugin's data folder), or null when the option is
     * empty or the file cannot be used (that is logged, and the map then uses its built-in icon).
     */
    protected fun loadCustomIcon(): BufferedImage? {
        val iconSetting = settings.iconSetting
        if (iconSetting.isEmpty()) return null
        return try {
            val folder = plugin.dataFolder.canonicalFile
            val file = File(folder, iconSetting).canonicalFile
            if (!file.path.startsWith(folder.path + File.separator)) {
                warn("$configPath.icon must name a file inside the plugin folder, using the built-in icon instead.")
                return null
            }
            ImageIO.read(file) ?: run {
                warn("'$iconSetting' ($configPath.icon) is not an image $mapName can read, using the built-in icon instead.")
                null
            }
        } catch (e: Exception) {
            warn("could not read the icon '$iconSetting' ($configPath.icon), using the built-in icon instead: $e")
            null
        }
    }

    companion object {
        /** How often a timer-based map looks for missing layers: 30 seconds. */
        const val SYNC_TICKS = 600L

        /** Fill colour of the built-in icon when the waystone's name has no colour code. */
        const val DEFAULT_ICON_COLOUR = 0x8FD3FF
    }
}
