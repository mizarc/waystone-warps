package dev.mizarc.waystonewarps.infrastructure.integrations

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.application.services.NoWaystoneStats
import dev.mizarc.waystonewarps.application.services.SwitchableRegionRules
import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import dev.mizarc.waystonewarps.application.services.WaystoneStats
import dev.mizarc.waystonewarps.interaction.localization.ExternalPlaceholders
import dev.mizarc.waystonewarps.infrastructure.integrations.placeholderapi.PlaceholderApiIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.plan.PlanData
import dev.mizarc.waystonewarps.infrastructure.integrations.plan.PlanIntegration
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.integrations.worldguard.WorldGuardIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.maps.BlueMapIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.maps.DynmapIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.maps.Pl3xMapIntegration
import dev.mizarc.waystonewarps.infrastructure.integrations.maps.SquaremapIntegration

/**
 * The list of integrations the [IntegrationManager] runs: **one line per integration**. Adding a plugin means a class
 * that implements [PluginIntegration] (a web map extends `WebMapIntegration`), a line here, an
 * `integrations.<configKey>.enabled` switch in config.yml and the plugin's name in `softdepend` (tests check both).
 *
 * The `create` lambdas are the only place that names the integration classes, and they run only after the manager has
 * seen the plugin is installed, so a map's own classes are never loaded without that map. Keep this object free of
 * any reference to another plugin's classes.
 *
 * Vault, Towny and Multiverse-Inventories are not here: they are services the rest of the plugin uses from the start,
 * so `WaystoneWarps` reads their `integrations.<key>.enabled` switch itself.
 */
object IntegrationRegistry {
    fun entries(
        plugin: WaystoneWarps,
        warpRepository: WarpRepository,
        regionRules: SwitchableRegionRules = SwitchableRegionRules(),
        stats: WaystoneStats = NoWaystoneStats,
        onExternalPlaceholders: (ExternalPlaceholders?) -> Unit = {}
    ): List<IntegrationEntry> = listOf(
        IntegrationEntry("BlueMap", "maps.bluemap", "BlueMap", "waystone markers") { BlueMapIntegration(plugin, warpRepository) },
        IntegrationEntry("dynmap", "maps.dynmap", "Dynmap", "waystone markers") { DynmapIntegration(plugin, warpRepository) },
        IntegrationEntry("squaremap", "maps.squaremap", "squaremap", "waystone markers") { SquaremapIntegration(plugin, warpRepository) },
        IntegrationEntry("Pl3xMap", "maps.pl3xmap", "Pl3xMap", "waystone markers") { Pl3xMapIntegration(plugin, warpRepository) },
        IntegrationEntry("WorldGuard", "worldguard", "WorldGuard", "region flags") {
            WorldGuardIntegration(regionRules) { plugin.logger.warning(it) }
        },
        IntegrationEntry("PlaceholderAPI", "placeholderapi", "PlaceholderAPI", "placeholders") {
            PlaceholderApiIntegration(plugin, WaystonePlaceholders(stats), onExternalPlaceholders)
        },
        IntegrationEntry("Plan", "plan", "Plan", "a Waystones tab") { PlanIntegration(plugin, PlanData(stats)) }
    )
}