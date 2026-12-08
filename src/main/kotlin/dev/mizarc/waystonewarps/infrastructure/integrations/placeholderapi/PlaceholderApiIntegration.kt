package dev.mizarc.waystonewarps.infrastructure.integrations.placeholderapi

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import dev.mizarc.waystonewarps.infrastructure.integrations.PluginIntegration
import dev.mizarc.waystonewarps.interaction.localization.ExternalPlaceholders

/**
 * PlaceholderAPI support, both directions: registers `%waystones_*%` for other plugins, and hands the message
 * resolver a way to look up other plugins' placeholders ([onExternal], null again on [disable]).
 *
 * Own `%waystones_*%` in this plugin's messages do not depend on this class (see `WaystoneWarps`), so they keep
 * working when PlaceholderAPI is missing or `integrations.placeholderapi.enabled` is false.
 */
class PlaceholderApiIntegration(
    private val plugin: WaystoneWarps,
    private val placeholders: WaystonePlaceholders,
    private val onExternal: (ExternalPlaceholders?) -> Unit
) : PluginIntegration {
    private var expansion: WaystonePlaceholderExpansion? = null

    override fun enable() {
        val created = WaystonePlaceholderExpansion(plugin, placeholders)
        expansion = created
        check(created.register()) { "PlaceholderAPI refused to register the waystones expansion" }
        onExternal(PapiExternalPlaceholders())
    }

    override fun disable() {
        onExternal(null)
        val old = expansion ?: return
        expansion = null
        try {
            old.unregister()
        } catch (e: Throwable) {
            // PlaceholderAPI may already be shutting down
            plugin.logger.fine("The waystones placeholder expansion could not be unregistered: ${e.message}")
        }
    }
}
