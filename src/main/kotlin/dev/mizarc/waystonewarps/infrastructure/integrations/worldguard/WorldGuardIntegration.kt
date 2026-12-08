package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

import dev.mizarc.waystonewarps.application.services.AllowAllRegionRules
import dev.mizarc.waystonewarps.application.services.SwitchableRegionRules
import dev.mizarc.waystonewarps.infrastructure.integrations.PluginIntegration

/**
 * Plugs WorldGuard's region query into the plugin's [SwitchableRegionRules] while the integration runs. The flags
 * themselves were registered in `onLoad()` (see [WorldGuardSupport]).
 */
class WorldGuardIntegration(
    private val rules: SwitchableRegionRules,
    private val warning: (String) -> Unit
) : PluginIntegration {
    override fun enable() {
        // Without its flags (WorldGuard started late or the registry refused them) there is nothing to check
        if (WorldGuardFlags.create == null && WorldGuardFlags.use == null && WorldGuardFlags.discover == null) {
            throw IllegalStateException("the waystone flags were not registered (WorldGuard must load before this plugin)")
        }
        rules.delegate = WorldGuardRegionRules(warning)
    }

    override fun disable() {
        rules.delegate = AllowAllRegionRules
    }
}
