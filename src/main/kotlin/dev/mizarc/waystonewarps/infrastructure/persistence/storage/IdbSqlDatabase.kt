package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import co.aikar.idb.Database
import co.aikar.idb.DbRow

/**
 * The SQLite database, through the same library as before. Parameters are passed on exactly as they always were, so
 * SQLite behaves as it did before MySQL support existed.
 */
class IdbSqlDatabase(
    private val db: Database,
    override val tables: Tables = Tables.DEFAULT
) : SqlDatabase {
    override val dialect: SqlDialect = SqlDialect.SQLITE

    override fun getResults(sql: String, vararg params: Any?): List<SqlRow> {
        val rows = db.getResults(sql, *params) ?: return emptyList()
        return rows.map { IdbRow(it) }
    }

    override fun getFirstRow(sql: String, vararg params: Any?): SqlRow? {
        val row = db.getFirstRow(sql, *params) ?: return null
        return IdbRow(row)
    }

    override fun executeUpdate(sql: String, vararg params: Any?): Int = db.executeUpdate(sql, *params)

    private class IdbRow(private val row: DbRow) : SqlRow {
        override fun getString(column: String): String? = row.getString(column)
        override fun getInt(column: String): Int? = row.getInt(column)
        // The library's own getter first; if it cannot convert the stored number, fall back to its text
        override fun getLong(column: String): Long? =
            runCatching { row.getLong(column) }.getOrNull() ?: runCatching { row.getString(column)?.trim()?.toLongOrNull() }.getOrNull()
    }
}
