package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.time.Instant

/** A database backup file: its name and when it was written. */
data class BackupInfo(val name: String, val time: Instant)

interface Storage {
    /** Used to read tables once at startup. Writes go through [writer]. */
    val connection: SqlDatabase

    /** Every INSERT, UPDATE and DELETE of the repositories goes through this. */
    val writer: DatabaseWriter

    /** Removes rows that point at waystones or groups that no longer exist. Run once after the schema is ready. */
    fun sanitizeOrphans()

    /** The newest database backup, or null when there is none or the database keeps no backups (MySQL). */
    fun lastBackup(): BackupInfo? = null

    /** Saves queued writes and releases resources. Called once when the plugin is disabled. */
    fun shutdown() {}
}
