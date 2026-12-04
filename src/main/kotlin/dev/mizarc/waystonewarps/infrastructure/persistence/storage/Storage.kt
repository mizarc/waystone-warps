package dev.mizarc.waystonewarps.infrastructure.persistence.storage

interface Storage {
    /** Used to read tables once at startup. Writes go through [writer]. */
    val connection: SqlDatabase

    /** Every INSERT, UPDATE and DELETE of the repositories goes through this. */
    val writer: DatabaseWriter

    /** Removes rows that point at waystones or groups that no longer exist. Run once after the schema is ready. */
    fun sanitizeOrphans()

    /** Saves queued writes and releases resources. Called once when the plugin is disabled. */
    fun shutdown() {}
}
