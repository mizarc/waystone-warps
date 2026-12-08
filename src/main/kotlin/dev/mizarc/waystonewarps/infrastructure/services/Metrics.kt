package dev.mizarc.waystonewarps.infrastructure.services

import org.bstats.bukkit.Metrics as BStatsMetrics
import org.bstats.charts.SimplePie
import org.bstats.charts.SingleLineChart
import org.bukkit.plugin.java.JavaPlugin

/**
 * Sends anonymous numbers to bStats (https://bstats.org/plugin/bukkit/Waystones/35925): which database, language,
 * integrations and Bedrock support servers use, and how many waystones they have. No player, world or waystone data.
 *
 * The chart callbacks run on bStats' own thread every few minutes, so each one reads cheap in-memory state only and
 * falls back to a neutral value on any error. bStats must be relocated in the shadow jar (build.gradle.kts), and
 * nothing in the tests may touch this class. [start] and [shutdown] never throw.
 */
class Metrics(
    private val plugin: JavaPlugin,
    private val databaseType: () -> String,
    private val language: () -> String,
    private val integrations: () -> List<String>,
    private val bedrockFormsActive: () -> Boolean,
    private val waystoneCount: () -> Int
) {
    private var metrics: BStatsMetrics? = null

    /** @return true when bStats started. A failure is logged and the plugin carries on without statistics. */
    fun start(): Boolean {
        return try {
            val bStats = BStatsMetrics(plugin, PLUGIN_ID)
            bStats.addCustomChart(SimplePie("database_type") { safe("unknown") { databaseType() } })
            bStats.addCustomChart(SimplePie("language") { safe("unknown") { language().uppercase() } })
            bStats.addCustomChart(SimplePie("active_integrations") {
                safe("none") { integrations().sorted().joinToString(", ").ifEmpty { "none" } }
            })
            bStats.addCustomChart(SimplePie("bedrock_forms_active") {
                safe("unknown") { if (bedrockFormsActive()) "yes" else "no" }
            })
            bStats.addCustomChart(SingleLineChart("waystones") { safe(0) { waystoneCount() } })
            metrics = bStats
            true
        } catch (e: Throwable) {
            plugin.logger.warning("Usage statistics (bStats) could not start: ${e.message}")
            false
        }
    }

    fun shutdown() {
        try {
            metrics?.shutdown()
        } catch (e: Throwable) {
            // Shutting down is best effort; the server is stopping anyway
        }
        metrics = null
    }

    private inline fun <T> safe(fallback: T, read: () -> T): T = try {
        read()
    } catch (e: Throwable) {
        fallback
    }

    companion object {
        const val PLUGIN_ID = 35925
    }
}
