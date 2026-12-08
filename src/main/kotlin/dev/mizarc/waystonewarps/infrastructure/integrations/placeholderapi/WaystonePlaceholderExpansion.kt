package dev.mizarc.waystonewarps.infrastructure.integrations.placeholderapi

import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.OfflinePlayer

/**
 * The `%waystones_<params>%` placeholders for every plugin that uses PlaceholderAPI (scoreboards, tab lists, chat).
 * The values come from [WaystonePlaceholders]; this class only adapts them to PlaceholderAPI. An unknown placeholder
 * returns null, which PlaceholderAPI leaves as written.
 *
 * Only created by [PlaceholderApiIntegration] after PlaceholderAPI is known to be installed.
 */
class WaystonePlaceholderExpansion(
    private val plugin: WaystoneWarps,
    private val placeholders: WaystonePlaceholders
) : PlaceholderExpansion() {
    private var failureLogged = false

    override fun getIdentifier(): String = "waystones"

    override fun getAuthor(): String = plugin.pluginMeta.authors.joinToString().ifEmpty { "WaystoneWarps" }

    override fun getVersion(): String = plugin.pluginMeta.version

    /** Stays registered when PlaceholderAPI reloads its expansions; the integration unregisters it on disable. */
    override fun persist(): Boolean = true

    override fun onRequest(player: OfflinePlayer?, params: String): String? {
        return try {
            placeholders.resolve(player?.uniqueId, params)
        } catch (e: Exception) {
            // A broken placeholder must not spam the console on every scoreboard refresh
            if (!failureLogged) {
                failureLogged = true
                plugin.logger.warning("The placeholder %waystones_$params% failed: ${e.message}")
            }
            null
        }
    }
}
