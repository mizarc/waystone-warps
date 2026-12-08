package dev.mizarc.waystonewarps.application.services

import java.time.Instant

/**
 * How the background database writer is doing. [queued] is the number of writes waiting or running. A statement is
 * one write; a batch is several statements saved in one transaction. [lastErrorAt] is epoch milliseconds, 0 for
 * "never".
 */
class WriterStatus(
    val async: Boolean,
    val queued: Int,
    val batches: Long,
    val statements: Long,
    val lastBatchMillis: Long,
    val lastErrorAt: Long,
    val lastErrorMessage: String?
)

/**
 * What the update checker knows. [availableVersion] is a newer release found by a check, null when none is known (or
 * nothing was checked yet). [staged] is true when that release's jar is already in the update folder. [lastFailure]
 * is why the last automatic check failed, null when it did not.
 */
class UpdateStatus(
    val enabled: Boolean,
    val availableVersion: String?,
    val staged: Boolean,
    val lastFailure: String?
)

/** The backup the database keeps. Null name and time: none yet. [kept] is false when this database type keeps none. */
class BackupStatus(val kept: Boolean, val name: String?, val time: Instant?)

/**
 * Everything the admin status view shows, read from memory only. [usageEnabled] is false when `usage_stats` is off or
 * the stored counters could not be read; the other usage numbers are 0 then. [auditEntries] counts the entries the
 * memory holds (the newest window), not the whole table.
 */
class StatusSnapshot(
    val now: Instant,
    val databaseType: String,
    val writer: WriterStatus,
    val waystones: Int,
    val discoveries: Int,
    val auditEntries: Int,
    val trashed: Int,
    val usageEnabled: Boolean,
    val usageWarpRows: Int,
    val usagePlayerRows: Int,
    val usageUnsaved: Int,
    val backup: BackupStatus,
    val integrations: List<String>,
    val update: UpdateStatus
)

/** Reads the status for the admin status view. Cheap and safe on any thread: no database access, no waiting. */
interface ServerStatus {
    fun snapshot(): StatusSnapshot
}
