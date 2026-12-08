package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The real transaction code: the MySQL runner on in-memory SQLite, and the SQLite writer on a real file. */
class StatementRunnersTest {
    /** [TransactionalSqlDatabase] on ONE connection, which is all the MySQL pool is for a test. */
    private class OneConnectionDb(private val jdbc: Connection) : TransactionalSqlDatabase {
        private val inner = ConnectionDatabase(jdbc, Tables.DEFAULT, SqlDialect.SQLITE)
        override val tables: Tables get() = inner.tables
        override val dialect: SqlDialect get() = inner.dialect
        override fun getResults(sql: String, vararg params: Any?): List<SqlRow> = inner.getResults(sql, *params)
        override fun executeUpdate(sql: String, vararg params: Any?): Int = inner.executeUpdate(sql, *params)

        override fun <T> inTransaction(block: (SqlDatabase) -> T): T {
            jdbc.autoCommit = false
            try {
                val result = block(inner)
                jdbc.commit()
                return result
            } catch (e: Throwable) {
                jdbc.rollback()
                throw e
            } finally {
                jdbc.autoCommit = true
            }
        }

        override fun <T> withLock(name: String, timeoutSeconds: Int, block: () -> T): T = block()
    }

    private fun insert(n: Int) = WriteStatement("INSERT INTO t (n) VALUES (?)", arrayOf<Any?>(n))

    private fun count(jdbc: Connection): Int = jdbc.createStatement().use { statement ->
        statement.executeQuery("SELECT COUNT(*) FROM t").use { it.next(); it.getInt(1) }
    }

    @Test
    fun `the MySQL runner saves a batch as a whole or not at all`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { jdbc ->
            jdbc.createStatement().use { it.execute("CREATE TABLE t (n INTEGER PRIMARY KEY)") }
            val runner = JdbcStatementRunner(OneConnectionDb(jdbc))
            assertTrue(runner.supportsTransactions())
            runner.runBatch(listOf(insert(1), insert(2)))
            assertEquals(2, count(jdbc))
            // The second statement repeats a primary key, so the first one of this batch must not stay either
            assertFailsWith<SQLException> { runner.runBatch(listOf(insert(3), insert(1))) }
            assertEquals(2, count(jdbc))
            runner.run("INSERT INTO t (n) VALUES (?)", arrayOf<Any?>(4))
            assertEquals(3, count(jdbc))
        }
    }

    @Test
    fun `an async SQLite writer saves a burst in order and a bad statement only skips itself`() {
        SqliteTestDb().use { db ->
            val storage = db.open(asyncWrites = true)
            storage.connection.executeUpdate("CREATE TABLE burst (n INTEGER)")
            for (i in 1..300) {
                if (i == 150) storage.writer.write("bad", "INSERT INTO missing_table (n) VALUES (?)", listOf(i)) {}
                storage.writer.write("n$i", "INSERT INTO burst (n) VALUES (?)", listOf(i)) {}
            }
            assertTrue(storage.writer.flush(15_000))
            val saved = storage.connection.getResults("SELECT n FROM burst ORDER BY rowid").map { it.getInt("n") }
            assertEquals((1..300).toList(), saved)
            assertEquals(0, storage.writer.pendingCount)
            assertTrue(storage.writer.statementsRun >= 300)
        }
    }
}
