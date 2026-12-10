package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import co.aikar.idb.Database
import java.sql.Connection
import java.sql.DriverManager

/**
 * The [StatementRunner] for MySQL and MariaDB. A single statement borrows a pooled connection, a batch runs on one
 * pooled connection inside [TransactionalSqlDatabase.inTransaction], which commits it as a whole or rolls it back.
 */
internal class JdbcStatementRunner(private val database: TransactionalSqlDatabase) : StatementRunner {
    override fun run(sql: String, params: Array<out Any?>) {
        database.executeUpdate(sql, *params)
    }

    override fun supportsTransactions(): Boolean = true

    override fun runBatch(statements: List<WriteStatement>) {
        database.inTransaction { transaction ->
            for (statement in statements) transaction.executeUpdate(statement.sql, *statement.params)
        }
    }
}

/**
 * The [StatementRunner] for SQLite. Single statements go through the pooled library as they always did. The pooled
 * library has no transaction support here, so a batch uses ONE plain JDBC connection of its own, opened on first use.
 *
 * That connection is only used by the writer thread (batches never overlap each other or the single statements,
 * because one thread runs them all), and every write goes through the writer when async writes are on. With async
 * writes off, [run] and [runBatch] share one lock, so two of our own writes never reach SQLite at the same moment. Batching is
 * never used with async writes off. The file is in WAL mode on any server that has started before, so readers on the
 * pooled connections are not blocked by a batch; SQLite itself waits (its busy timeout) if two connections ever meet.
 *
 * A failed batch is rolled back and the connection is closed and replaced, so a broken connection is never reused.
 * [close] must run after the writer has stopped and before the WAL checkpoint at shutdown.
 */
internal class SqliteStatementRunner(
    private val idb: Database,
    private val jdbcUrl: String
) : StatementRunner {
    private var batchConnection: Connection? = null

    // Synchronized: with async writes off, region threads (Folia) or several callers write at once. SQLite has ONE
    // writer, and two pooled connections that meet get SQLITE_BUSY once the busy timeout (3 s) runs out under load.
    // A lock in front costs nothing (SQLite would serialise them anyway) and makes the busy error impossible between us.
    @Synchronized
    override fun run(sql: String, params: Array<out Any?>) {
        idb.executeUpdate(sql, *params)
    }

    override fun supportsTransactions(): Boolean = true

    @Synchronized
    override fun runBatch(statements: List<WriteStatement>) {
        val connection = batchConnection ?: DriverManager.getConnection(jdbcUrl).also { batchConnection = it }
        try {
            connection.autoCommit = false
            for (statement in statements) Jdbc.update(connection, statement.sql, statement.params)
            connection.commit()
        } catch (e: Throwable) {
            runCatching { connection.rollback() }
            runCatching { connection.close() }
            batchConnection = null
            throw e
        }
    }

    @Synchronized
    fun close() {
        runCatching { batchConnection?.close() }
        batchConnection = null
    }
}
