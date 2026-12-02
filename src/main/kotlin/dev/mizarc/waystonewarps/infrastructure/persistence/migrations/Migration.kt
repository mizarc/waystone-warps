package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

interface Migration {
    val fromVersion: Int
    val toVersion: Int

    fun migrate(db: Database)
}

/** Adds a column unless the table already has it, so a migration can safely run again and real errors still surface. */
internal fun Database.addColumnIfMissing(table: String, column: String, definition: String) {
    val exists = getResults("PRAGMA table_info($table);").any { it.getString("name").equals(column, ignoreCase = true) }
    if (!exists) executeUpdate("ALTER TABLE $table ADD COLUMN $column $definition;")
}
