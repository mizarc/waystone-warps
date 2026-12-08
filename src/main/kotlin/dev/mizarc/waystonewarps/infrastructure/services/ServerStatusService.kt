package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.BackupStatus
import dev.mizarc.waystonewarps.application.services.ServerStatus
import dev.mizarc.waystonewarps.application.services.StatusSnapshot
import dev.mizarc.waystonewarps.application.services.UpdateStatus
import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.application.services.WriterStatus
import dev.mizarc.waystonewarps.domain.audit.AuditLogRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.DatabaseWriter
import java.time.Instant

/**
 * Collects the admin status view from the repositories, the usage counters and a few lambdas (the parts that live in
 * the plugin class: the writer, the backup, the running integrations and the update checker). Everything is read from
 * memory; the one exception is the backup, which is a directory listing. A lambda is called on every [snapshot], so
 * a value that changes (a reload that restarts the integrations) is always current.
 */
class ServerStatusService(
    private val databaseType: String,
    private val warps: WarpRepository,
    private val discoveries: DiscoveryRepository,
    private val audit: AuditLogRepository,
    private val trash: DeletedWarpRepository,
    private val usage: UsageStats,
    private val writer: () -> WriterStatus,
    private val backup: () -> BackupStatus,
    private val integrations: () -> List<String>,
    private val update: () -> UpdateStatus,
    private val clock: () -> Instant = { Instant.now() }
) : ServerStatus {

    override fun snapshot(): StatusSnapshot {
        val usageOn = usage.enabled
        return StatusSnapshot(
            now = clock(),
            databaseType = databaseType,
            writer = writer(),
            waystones = warps.getAll().size,
            discoveries = discoveries.count(),
            auditEntries = audit.count(),
            trashed = trash.count(),
            usageEnabled = usageOn,
            usageWarpRows = if (usageOn) usage.warpRows() else 0,
            usagePlayerRows = if (usageOn) usage.playerRows() else 0,
            usageUnsaved = if (usageOn) usage.dirtyCount() else 0,
            backup = backup(),
            integrations = integrations(),
            update = update()
        )
    }

    companion object {
        /** The numbers the database writer keeps about itself, as the status view wants them. */
        fun writerStatus(writer: DatabaseWriter): WriterStatus = WriterStatus(
            async = writer.async,
            queued = writer.pendingCount,
            batches = writer.batchesRun,
            statements = writer.statementsRun,
            lastBatchMillis = writer.lastBatchMillis,
            lastErrorAt = writer.lastErrorAt,
            lastErrorMessage = writer.lastErrorMessage
        )
    }
}
