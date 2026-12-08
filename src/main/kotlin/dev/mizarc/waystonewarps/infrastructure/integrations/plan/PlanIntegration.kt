package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import com.djrapitops.plan.extension.ExtensionService
import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.infrastructure.integrations.PluginIntegration
import io.papermc.paper.threadedregions.scheduler.ScheduledTask
import org.bukkit.Bukkit
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/**
 * Registers the Waystones tab with Plan. Only this package names Plan classes. Plan keeps the extension for the
 * server's lifetime; [disable] unregisters it so an integration reload does not register it twice.
 *
 * On the one start that updates from 1.9.0 it also registers [LegacyWaystoneWarpsExtension] for a minute, so Plan
 * overwrites the old 3-column table, and then unregisters it for good (see [PlanLegacyEntry]).
 */
class PlanIntegration(private val plugin: WaystoneWarps, private val data: PlanData) : PluginIntegration {
    private var extension: WaystonesDataExtension? = null
    private var legacy: LegacyWaystoneWarpsExtension? = null
    private var legacyTask: ScheduledTask? = null

    override fun enable() {
        val created = WaystonesDataExtension(data)
        val caller = ExtensionService.getInstance().register(created)
        check(caller.isPresent) { "Plan did not accept the Waystones extension" }
        extension = created
        if (plugin.takePlanCleanup()) cleanOldEntry()
    }

    /** Best effort. Plan stores the new table definition when the extension registers; the removal comes later. */
    private fun cleanOldEntry() {
        try {
            val old = LegacyWaystoneWarpsExtension()
            if (!ExtensionService.getInstance().register(old).isPresent) return
            legacy = old
            legacyTask = Bukkit.getAsyncScheduler().runDelayed(
                plugin, Consumer { removeLegacy() }, REMOVE_AFTER_SECONDS, TimeUnit.SECONDS
            )
        } catch (e: Throwable) {
            plugin.logger.fine("The old Plan entry could not be cleaned up: ${e.message}")
        }
    }

    @Synchronized
    private fun removeLegacy() {
        legacyTask?.cancel()
        legacyTask = null
        val old = legacy ?: return
        legacy = null
        try {
            ExtensionService.getInstance().unregister(old)
        } catch (e: Throwable) {
            plugin.logger.fine("The old Plan entry could not be unregistered: ${e.message}")
        }
    }

    override fun disable() {
        removeLegacy()
        val old = extension ?: return
        extension = null
        try {
            ExtensionService.getInstance().unregister(old)
        } catch (e: Throwable) {
            // Plan may already be shutting down
            plugin.logger.fine("The Plan extension could not be unregistered: ${e.message}")
        }
    }

    private companion object {
        const val REMOVE_AFTER_SECONDS = 60L
    }
}
