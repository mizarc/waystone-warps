package dev.mizarc.waystonewarps.infrastructure.integrations

/**
 * How the manager finds and builds one integration.
 *
 * @property pluginName The exact Bukkit plugin name (`dynmap`, `Pl3xMap`). It must also be in `softdepend`.
 * @property configKey The path under `integrations:` of the section that holds `enabled` (`maps.bluemap`).
 * @property displayName How the console names it.
 * @property purpose What it does, for the "detected; ... enabled" console line.
 * @property create Builds the integration. Called only when the plugin is installed and the integration is enabled in
 * the config, so it may touch the other plugin's classes.
 */
class IntegrationEntry(
    val pluginName: String,
    val configKey: String,
    val displayName: String = pluginName,
    val purpose: String = "integration",
    val create: () -> PluginIntegration
)

/**
 * Starts and stops every [PluginIntegration] and is the only place that decides whether one runs: its
 * `integrations.<configKey>.enabled` switch is on and its plugin is installed. A missing plugin is silent. An
 * integration that fails to start is logged once and never stops the plugin or the other integrations.
 *
 * Pure Kotlin: the checks and the log come in as lambdas, so it is unit tested without a server.
 */
class IntegrationManager(
    private val entries: List<IntegrationEntry>,
    private val isPluginInstalled: (String) -> Boolean,
    private val isEnabledInConfig: (String) -> Boolean,
    private val info: (String) -> Unit,
    private val warning: (String) -> Unit
) {
    private class Running(val entry: IntegrationEntry, val integration: PluginIntegration)

    private val running = ArrayList<Running>()

    /** Starts every integration that is switched on and whose plugin is installed. Ones already running stay. */
    @Synchronized
    fun enableAll() {
        for (entry in entries) {
            if (running.any { it.entry === entry }) continue
            if (!isEnabledInConfig(entry.configKey) || !isPluginInstalled(entry.pluginName)) continue
            var integration: PluginIntegration? = null
            try {
                integration = entry.create()
                integration.enable()
                running += Running(entry, integration)
                info("${entry.displayName} detected; ${entry.purpose} enabled.")
            } catch (e: Throwable) {
                warning("${entry.displayName} was found but its ${entry.purpose} could not start: ${e.message ?: e}")
                // A half-started integration may already have registered a listener or a task
                try {
                    integration?.disable()
                } catch (ignored: Throwable) {
                    // It never got going, so there is nothing to clean up
                }
            }
        }
    }

    /** Stops every running integration, the last started first. One that fails to stop does not keep the rest running. */
    @Synchronized
    fun disableAll() {
        for (item in running.asReversed()) {
            try {
                item.integration.disable()
            } catch (e: Throwable) {
                warning("${item.entry.displayName} could not be stopped cleanly: ${e.message ?: e}")
            }
        }
        running.clear()
    }

    /** Stops everything and starts it again with the current config (`/ww reload`). */
    @Synchronized
    fun reload() {
        disableAll()
        enableAll()
    }

    /** The display names of the integrations that are running now, for the admin status view. */
    @Synchronized
    fun activeNames(): List<String> = running.map { it.entry.displayName }
}
