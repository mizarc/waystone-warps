package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import com.djrapitops.plan.extension.ExtensionService
import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.infrastructure.integrations.PluginIntegration

/**
 * Registers the Waystones tab with Plan. Only this package names Plan classes. Plan keeps the extension for the
 * server's lifetime; [disable] unregisters it so an integration reload does not register it twice.
 */
class PlanIntegration(private val plugin: WaystoneWarps, private val data: PlanData) : PluginIntegration {
    private var extension: WaystonesDataExtension? = null

    override fun enable() {
        val created = WaystonesDataExtension(data)
        val caller = ExtensionService.getInstance().register(created)
        check(caller.isPresent) { "Plan did not accept the Waystones extension" }
        extension = created
    }

    override fun disable() {
        val old = extension ?: return
        extension = null
        try {
            ExtensionService.getInstance().unregister(old)
        } catch (e: Throwable) {
            // Plan may already be shutting down
            plugin.logger.fine("The Plan extension could not be unregistered: ${e.message}")
        }
    }
}
