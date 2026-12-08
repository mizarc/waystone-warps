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
        // SQLite hands back an Integer for a number that fits in an int and a Long for a larger one, and the library's
        // own getters do not convert between the two reliably (a small counter came back as null). Read the raw value
        // through the Map interface and convert it here; a text value is parsed as a last resort.
        override fun getLong(column: String): Long? = when (val value = (row as Map<*, *>)[column]) {
            null -> null
            is Number -> value.toLong()
            is Boolean -> if (value) 1L else 0L
            else -> value.toString().trim().toLongOrNull()
        }
    }
}
