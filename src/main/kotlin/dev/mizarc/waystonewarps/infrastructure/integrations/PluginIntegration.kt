package dev.mizarc.waystonewarps.infrastructure.integrations

/**
 * One optional connection to another plugin (a web map, for example).
 *
 * An integration may reference the other plugin's classes directly, because the [IntegrationManager] only creates it
 * after it has checked that the plugin is installed. It must never be referenced from code that runs without that
 * plugin. The names the manager needs for that check (plugin name, config key) are not on this interface but on the
 * [IntegrationEntry], since they have to be known before the integration may be created.
 */
interface PluginIntegration {
    /** Starts the integration. May throw; the manager then calls [disable] and carries on without it. */
    fun enable()

    /** Stops it and removes whatever it added to the other plugin. Must be safe to call after a failed [enable]. */
    fun disable()
}