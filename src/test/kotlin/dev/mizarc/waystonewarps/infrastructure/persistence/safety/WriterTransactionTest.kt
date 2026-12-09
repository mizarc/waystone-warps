package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SQLiteStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqliteStatementRunner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.WriteStatement
import java.sql.SQLIntegrityConstraintViolationException
import java.util.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Batches are all or nothing on the real SQLite runner, and a bad statement only ever skips itself in the writer. */
class WriterTransactionTest {
    private val dbs = mutableListOf<SqliteTestDb>()

    @AfterTest
    fun cleanUp() = dbs.forEach { it.close() }

    private fun insert(key: String) =
        WriteStatement("INSERT INTO warp_usage (warpId, teleports, lastUsed) VALUES (?, ?, ?)", arrayOf<Any?>(key, 1, 1))

    private fun rows(storage: SQLiteStorage): Int =
        storage.connection.getFirstRow("SELECT COUNT(*) AS c FROM warp_usage")?.getInt("c") ?: -1

    private fun open(): Pair<SQLiteStorage, SqliteStatementRunner> {
        val db = SqliteTestDb().also { dbs += it }
        val storage = db.open()
        return storage to SqliteStatementRunner(storage.idb, "jdbc:sqlite:${db.file.path}")
    }

    private fun duplicate(prefix: String): (String, Int) -> Throwable? =
        { sql, _ -> if (sql.startsWith(prefix)) SQLIntegrityConstraintViolationException(sql) else null }

    @Test
    fun aBatchThatFailsHalfwayLeavesNothingOfItselfInTheDatabase() {
        val (storage, runner) = open()
        try {
            assertFails { runner.runBatch(listOf(insert("a"), insert("b"), insert("a"))) }
            assertEquals(0, rows(storage), "the first two statements of the failed batch were kept")
        } finally {
            runner.close()
        }
    }

    @Test
    fun theBatchAfterAFailedBatchStillCommits() {
        val (storage, runner) = open()
        try {
            assertFails { runner.runBatch(listOf(insert("a"), insert("a"))) }
            runner.runBatch(listOf(insert("c"), insert("d")))
            assertEquals(2, rows(storage), "the runner could not recover after a failed batch")
        } finally {
            runner.close()
        }
    }

    @Test
    fun aBadStatementInTheMiddleOfAPileUpSkipsOnlyItselfAndKeepsTheOrder() {
        val runner = ScriptedRunner()
        runner.failure = duplicate("BAD")
        withWriter(runner) { writer ->
            runner.pileUp(writer, "GATE", listOf("S1", "S2", "BAD", "S3", "S4"))
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals(listOf("GATE", "S1", "S2", "S3", "S4"), runner.saved.toList())
            assertEquals(1, runner.attempts.getValue("BAD").get(), "a permanent error was tried more than once")
            assertEquals(0, writer.pendingCount)
        }
    }

    @Test
    fun laterBatchesStillRunAfterAFailedBatch() {
        val runner = ScriptedRunner()
        runner.failure = duplicate("BAD")
        withWriter(runner) { writer ->
            runner.pileUp(writer, "GATE", listOf("S1", "BAD", "S2"))
            assertTrue(writer.flush(WAIT_MILLIS))
            for (sql in listOf("S3", "S4")) writer.write("test", sql, emptyList()) {}
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals(listOf("GATE", "S1", "S2", "S3", "S4"), runner.saved.toList())
            assertEquals("BAD", writer.lastErrorMessage, "the failure was not recorded for the status command")
        }
    }

    @Test
    fun manyBadStatementsInALongPileUpAreEachTriedOnceAndEveryGoodOneIsSavedInOrder() {
        for (seed in 1..3 * repeatFactor()) {
            val random = Random(seed.toLong())
            val names = (1..60).map { if (random.nextInt(7) == 0) "BAD$it" else "S$it" }
            val runner = ScriptedRunner()
            runner.failure = duplicate("BAD")
            withWriter(runner, batchMax = 2 + random.nextInt(30)) { writer ->
                runner.pileUp(writer, "GATE", names)
                assertTrue(writer.flush(WAIT_MILLIS), "seed $seed")
                assertEquals(listOf("GATE") + names.filter { !it.startsWith("BAD") }, runner.saved.toList(), "seed $seed")
                for (bad in names.filter { it.startsWith("BAD") }) {
                    assertEquals(1, runner.attempts.getValue(bad).get(), "seed $seed: $bad was retried")
                }
            }
        }
    }
}
