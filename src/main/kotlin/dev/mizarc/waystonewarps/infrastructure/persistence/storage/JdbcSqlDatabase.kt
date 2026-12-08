package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

/** One row read from a JDBC result. Column names are matched without regard to case. */
internal class JdbcRow(private val values: Map<String, Any?>) : SqlRow {
    override fun getString(column: String): String? = when (val value = values[column.lowercase()]) {
        null -> null
        is String -> value
        is ByteArray -> String(value, Charsets.UTF_8)
        else -> value.toString()
    }

    override fun getInt(column: String): Int? = when (val value = values[column.lowercase()]) {
        null -> null
        is Number -> value.toInt()
        is Boolean -> if (value) 1 else 0
        else -> value.toString().trim().toIntOrNull()
    }

    override fun getLong(column: String): Long? = when (val value = values[column.lowercase()]) {
        null -> null
        is Number -> value.toLong()
        is Boolean -> if (value) 1L else 0L
        else -> value.toString().trim().toLongOrNull()
    }
}

/** Plain JDBC helpers. They take a connection and never close it. */
internal object Jdbc {
    private const val BATCH_SIZE = 500

    /**
     * Gives each parameter to the driver in a form it cannot misread. Drivers turn objects they do not know into
     * serialized Java blobs, so UUIDs, Instants and enums are always sent as text.
     */
    fun bind(statement: PreparedStatement, params: Array<out Any?>) {
        for ((position, raw) in params.withIndex()) {
            val index = position + 1
            when (val value = raw) {
                null -> statement.setNull(index, Types.VARCHAR)
                is String -> statement.setString(index, value)
                is UUID -> statement.setString(index, value.toString())
                is Instant -> statement.setString(index, value.toString())
                is Enum<*> -> statement.setString(index, value.name)
                is Boolean -> statement.setInt(index, if (value) 1 else 0)
                is Int -> statement.setInt(index, value)
                is Long -> statement.setLong(index, value)
                is Short -> statement.setInt(index, value.toInt())
                is Byte -> statement.setInt(index, value.toInt())
                is Double -> statement.setDouble(index, value)
                is Float -> statement.setFloat(index, value)
                else -> statement.setString(index, value.toString())
            }
        }
    }

    fun readRows(resultSet: ResultSet): List<SqlRow> {
        val meta = resultSet.metaData
        val count = meta.columnCount
        val labels = Array(count) { meta.getColumnLabel(it + 1).lowercase() }
        val rows = ArrayList<SqlRow>()
        while (resultSet.next()) {
            val values = HashMap<String, Any?>(count * 2)
            for (i in 0 until count) values[labels[i]] = resultSet.getObject(i + 1)
            rows.add(JdbcRow(values))
        }
        return rows
    }

    fun query(connection: Connection, sql: String, params: Array<out Any?>): List<SqlRow> =
        connection.prepareStatement(sql).use { statement ->
            bind(statement, params)
            statement.executeQuery().use { readRows(it) }
        }

    fun update(connection: Connection, sql: String, params: Array<out Any?>): Int =
        connection.prepareStatement(sql).use { statement ->
            bind(statement, params)
            statement.executeUpdate()
        }

    fun batch(connection: Connection, sql: String, rows: List<List<Any?>>): Int {
        if (rows.isEmpty()) return 0
        connection.prepareStatement(sql).use { statement ->
            var queued = 0
            for (row in rows) {
                bind(statement, row.toTypedArray())
                statement.addBatch()
                queued++
                if (queued == BATCH_SIZE) {
                    statement.executeBatch()
                    queued = 0
                }
            }
            if (queued > 0) statement.executeBatch()
        }
        return rows.size
    }
}

/** A [SqlDatabase] bound to one open connection. The caller owns the connection. */
internal class ConnectionDatabase(
    private val connection: Connection,
    override val tables: Tables,
    override val dialect: SqlDialect
) : SqlDatabase {
    override fun getResults(sql: String, vararg params: Any?): List<SqlRow> = Jdbc.query(connection, sql, params)
    override fun executeUpdate(sql: String, vararg params: Any?): Int = Jdbc.update(connection, sql, params)
    override fun executeBatch(sql: String, rows: List<List<Any?>>): Int = Jdbc.batch(connection, sql, rows)
}

/** A MySQL or MariaDB database, through a connection pool. Each call borrows a connection and gives it back. */
class JdbcSqlDatabase(
    private val dataSource: DataSource,
    override val tables: Tables,
    override val dialect: SqlDialect = SqlDialect.MYSQL
) : TransactionalSqlDatabase {
    override fun getResults(sql: String, vararg params: Any?): List<SqlRow> =
        dataSource.connection.use { Jdbc.query(it, sql, params) }

    override fun executeUpdate(sql: String, vararg params: Any?): Int =
        dataSource.connection.use { Jdbc.update(it, sql, params) }

    override fun executeBatch(sql: String, rows: List<List<Any?>>): Int =
        dataSource.connection.use { Jdbc.batch(it, sql, rows) }

    override fun <T> inTransaction(block: (SqlDatabase) -> T): T =
        dataSource.connection.use { connection ->
            val previousAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                val result = block(ConnectionDatabase(connection, tables, dialect))
                connection.commit()
                result
            } catch (e: Throwable) {
                runCatching { connection.rollback() }
                throw e
            } finally {
                runCatching { connection.autoCommit = previousAutoCommit }
            }
        }

    /**
     * MySQL and MariaDB lock names belong to the connection that took them, so one connection is held for the whole
     * block and the block itself uses other connections from the pool (the pool therefore needs at least two).
     */
    override fun <T> withLock(name: String, timeoutSeconds: Int, block: () -> T): T =
        dataSource.connection.use { connection ->
            val acquired = Jdbc.query(connection, "SELECT GET_LOCK(?, ?) AS acquired", arrayOf<Any?>(name, timeoutSeconds))
                .firstOrNull()?.getInt("acquired") ?: 0
            if (acquired != 1) {
                throw IllegalStateException(
                    "Could not get the database lock '$name' within $timeoutSeconds seconds. " +
                        "Another server may be starting against the same database and tables."
                )
            }
            try {
                block()
            } finally {
                runCatching { Jdbc.query(connection, "SELECT RELEASE_LOCK(?) AS released", arrayOf(name)) }
            }
        }
}
