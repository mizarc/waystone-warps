package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.actions.administration.InactiveWarpCleanup
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PlayerActivity
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import java.time.Instant
import java.util.UUID
import java.util.logging.Logger

/**
 * Runs the inactive-owner cleanup across threads: the waystones are read on the global thread, the last-seen times
 * (player data files) on an async thread, and the result is handed back on the global thread, where changes are made.
 */
class InactiveCleanupRunner(
    private val platform: PlatformScheduler,
    private val cleanup: InactiveWarpCleanup,
    private val activity: PlayerActivity,
    private val config: ConfigService,
    private val logger: Logger
) {
    /** Finds the waystones inactive for [days] days and gives them to [whenDone], on the global thread. */
    fun scan(days: Int, whenDone: (List<InactiveWarps.Inactive>) -> Unit) {
        platform.runGlobal {
            val entries = try {
                cleanup.snapshot()
            } catch (e: Exception) {
                logger.warning("Looking for inactive waystones failed: ${e.message}")
                return@runGlobal
            }
            // Only waystones that have been quiet themselves need their people looked up
            val people = HashSet<UUID>()
            InactiveWarps.candidates(entries, Instant.now(), days).forEach { people += it.people }
            platform.runAsync {
                val seen = HashMap<UUID, Instant?>()
                try {
                    people.forEach { seen[it] = activity.lastSeen(it) }
                } catch (e: Exception) {
                    logger.warning("Looking for inactive waystones failed: ${e.message}")
                    return@runAsync
                }
                platform.runGlobal {
                    try {
                        whenDone(cleanup.find(entries, days) { seen[it] })
                    } catch (e: Exception) {
                        logger.warning("Looking for inactive waystones failed: ${e.message}")
                    }
                }
            }
        }
    }

    /** One scheduled check with the settings from config.yml. Does nothing while `inactive_owner_days` is 0. */
    fun runConfigured() {
        val days = config.getInactiveOwnerDays()
        if (days <= 0) return
        val action = config.getInactiveOwnerAction()
        scan(days) { found ->
            if (found.isEmpty()) return@scan
            val outcome = cleanup.apply(found, action, days)
            when (action) {
                InactiveAction.FLAG -> if (outcome.newlyFlagged > 0) logger.info(
                    "${outcome.flagged} waystone(s) have had no activity from their owner and co-owners for $days days " +
                        "(${outcome.newlyFlagged} new). List them with /ww waystones inactive."
                )
                InactiveAction.GLOBAL -> if (outcome.madeGlobal > 0) logger.info(
                    "Made ${outcome.madeGlobal} inactive waystone(s) global (no activity from their owner for $days days)."
                )
                InactiveAction.REMOVE -> if (outcome.removed > 0) logger.info(
                    "Removed ${outcome.removed} inactive waystone(s) (no activity from their owner for $days days)." +
                        if (config.getSoftDeleteDays() != 0) " They are in the trash." else ""
                )
            }
            if (outcome.skipped > 0) logger.info("Skipped ${outcome.skipped} inactive waystone(s) that changed or whose owner is back.")
        }
    }
}
