package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import java.util.logging.Logger

/**
 * Reads audit entries that are older than the in-memory window. The database is read on an async thread, and the
 * answer is handed back on the global thread, like the inactive-owner scan.
 */
class AuditSearchRunner(
    private val platform: PlatformScheduler,
    private val auditLog: AuditLog,
    private val logger: Logger
) {
    /**
     * Finds up to [limit] older entries that match [filter] and gives them to [whenDone] on the global thread, or null
     * when the database could not be read (the reason is logged). A caller that must touch a player hops to the
     * player's thread from there.
     */
    fun older(filter: AuditFilter, limit: Int, whenDone: (List<AuditEntry>?) -> Unit) {
        platform.runAsync {
            val found = try {
                auditLog.searchOlder(filter, limit)
            } catch (e: Exception) {
                logger.warning("Reading older audit log entries failed: ${e.message}")
                null
            }
            platform.runGlobal {
                try {
                    whenDone(found)
                } catch (e: Exception) {
                    logger.warning("Showing older audit log entries failed: ${e.message}")
                }
            }
        }
    }
}
