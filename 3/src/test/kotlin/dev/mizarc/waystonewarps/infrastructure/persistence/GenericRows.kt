package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import java.util.UUID

/**
 * Reads and fills tables without knowing their columns, using SQLite's own table list. Used by the tests that must keep
 * working when a table or column is added later (every-version upgrade, orphan cleanup coverage).
 */
internal object GenericRows {
    class Column(val name: String, val type: String)

    fun tables(db: SqlDatabase): List<String> =
        db.getResults("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").map { it.getString("name")!! }

    fun columns(db: SqlDatabase, table: String): List<Column> =
        db.getResults("PRAGMA table_info($table)").map { Column(it.getString("name")!!, it.getString("type") ?: "") }

    private fun valueFor(column: Column, table: String, row: Int, index: Int): Any {
        val name = column.name.lowercase()
        val type = column.type.uppercase()
        return when {
            name == "id" || name.endsWith("id") -> UUID.randomUUID().toString()
            name.contains("time") -> "2026-01-0${row + 1}T00:00:00Z"
            name == "accesslevel" -> "PUBLIC"
            type.contains("INT") || type.contains("BOOL") -> row * 100 + index + 1
            else -> "text-$table-${column.name}-$row"
        }
    }

    /** Inserts one row with a plausible value in every column; [overrides] replaces chosen columns. */
    fun insertRow(db: SqlDatabase, table: String, overrides: Map<String, Any?> = emptyMap(), row: Int = 0) {
        val columns = columns(db, table)
        val values = columns.mapIndexed { index, column ->
            if (overrides.containsKey(column.name)) overrides[column.name] else valueFor(column, table, row, index)
        }
        db.executeUpdate(
            "INSERT INTO $table (${columns.joinToString { "\"${it.name}\"" }}) VALUES (${columns.joinToString { "?" }})",
            *values.toTypedArray()
        )
    }

    /** Every row of [table] as text, for the given columns, in a stable order. */
    fun dump(db: SqlDatabase, table: String, columns: List<String>): List<Map<String, String?>> {
        val select = columns.joinToString { "CAST(\"$it\" AS TEXT) AS \"$it\"" }
        return db.getResults("SELECT $select FROM $table")
            .map { row -> columns.associateWith { row.getString(it) } }
            .sortedBy { it.toString() }
    }
}
