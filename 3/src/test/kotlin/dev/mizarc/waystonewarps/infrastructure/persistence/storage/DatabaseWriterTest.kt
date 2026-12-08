package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.sql.SQLException
import java.sql.SQLIntegrityConstraintViolationException
import java.sql.SQLRecoverableException
import java.sql.SQLTransientConnectionException
import java.util.Collections
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class DatabaseWriterTest {
    private val quiet: Logger = Logger.getLogger("DatabaseWriterTest").also { it.useParentHandlers = false }

    /** Records every statement that reached the "database", in order, and the thread that ran it. */
    private class Recorder {
        val statements: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
        val threads: MutableSet<String> = Collections.synchronizedSet(mutableSetOf<String>())
        var failure: (String, Int) -> Exception? = { _, _ -> null }
        private val attempts = HashMap<String, Int>()

        val runner = StatementRunner { sql, _ ->
            val attempt = synchronized(attempts) { attempts.merge(sql, 1, Int::plus)!! }
            failure(sql, attempt)?.let { throw it }
            threads.add(Thread.currentThread().name)
            statements.add(sql)
        }
    }

    private fun writer(recorder: Recorder, async: Boolean) =
        DatabaseWriter(recorder.runner, async, quiet) { 1L }

    @Test
    fun `sync write runs on the caller and applies the cache after the database`() {
        val recorder = Recorder()
        val order = mutableListOf<String>()
        val w = DatabaseWriter(StatementRunner { sql, _ -> order += "db:$sql" }, false, quiet)
        w.write("x", "A", emptyList()) { order += "cache" }
        assertEquals(listOf("db:A", "cache"), order)
        assertTrue(recorder.statements.isEmpty())
    }

    @Test
    fun `sync write failure reaches the caller and leaves the cache alone`() {
        val recorder = Recorder()
        recorder.failure = { _, _ -> SQLException("boom") }
        val w = writer(recorder, async = false)
        var cached = false
        assertFailsWith<SQLException> { w.write("x", "A", emptyList()) { cached = true } }
        assertFalse(cached)
    }

    @Test
    fun `async write updates the cache first and saves on another thread`() {
        val recorder = Recorder()
        val w = writer(recorder, async = true)
        var cachedAtCall = false
        w.write("x", "A", emptyList()) { cachedAtCall = true }
        assertTrue(cachedAtCall)
        assertTrue(w.flush(5_000))
        assertEquals(listOf("A"), recorder.statements.toList())
        assertEquals(setOf("Waystones-DB-Writer"), recorder.threads.toSet())
        w.shutdown()
    }

    @Test
    fun `async writes reach the database in the order they were issued`() {
        val recorder = Recorder()
        val w = writer(recorder, async = true)
        val expected = (1..200).map { "S$it" }
        expected.forEach { w.write(it, it, emptyList()) {} }
        assertTrue(w.flush(5_000))
        assertEquals(expected, recorder.statements.toList())
        w.shutdown()
    }

    @Test
    fun `a failed async write does not reach the caller`() {
        val recorder = Recorder()
        recorder.failure = { _, _ -> SQLIntegrityConstraintViolationException("duplicate") }
        val w = writer(recorder, async = true)
        w.write("x", "A", emptyList()) {}
        assertTrue(w.flush(5_000))
        w.shutdown()
    }

    @Test
    fun `a temporary failure is retried and later writes wait behind it`() {
        val recorder = Recorder()
        // The first statement fails three times with a busy database, then works
        recorder.failure = { sql, attempt -> if (sql == "A" && attempt <= 3) SQLException("[SQLITE_BUSY] database is locked") else null }
        val w = writer(recorder, async = true)
        w.write("a", "A", emptyList()) {}
        w.write("b", "B", emptyList()) {}
        assertTrue(w.flush(5_000))
        assertEquals(listOf("A", "B"), recorder.statements.toList())
        w.shutdown()
    }

    @Test
    fun `a permanent failure is skipped and the next write still runs`() {
        val recorder = Recorder()
        recorder.failure = { sql, _ -> if (sql == "BAD") SQLIntegrityConstraintViolationException("no") else null }
        val w = writer(recorder, async = true)
        w.write("a", "A", emptyList()) {}
        w.write("bad", "BAD", emptyList()) {}
        w.write("c", "C", emptyList()) {}
        assertTrue(w.flush(5_000))
        assertEquals(listOf("A", "C"), recorder.statements.toList())
        assertEquals(0, w.pendingCount)
        w.shutdown()
    }

    @Test
    fun `shutdown saves everything that is still queued`() {
        val recorder = Recorder()
        val gate = java.util.concurrent.CountDownLatch(1)
        val runner = StatementRunner { sql, params ->
            if (sql == "FIRST") gate.await()
            recorder.runner.run(sql, params)
        }
        val w = DatabaseWriter(runner, true, quiet) { 1L }
        w.write("1", "FIRST", emptyList()) {}
        (1..20).forEach { w.write("$it", "S$it", emptyList()) {} }
        // FIRST holds the writer, so the rest is still queued when shutdown starts
        Thread { Thread.sleep(50); gate.countDown() }.start()
        w.shutdown(5_000)
        assertEquals(listOf("FIRST") + (1..20).map { "S$it" }, recorder.statements.toList())
    }

    @Test
    fun `shutdown gives up on a database that stays down and does not hang`() {
        val recorder = Recorder()
        recorder.failure = { _, _ -> SQLTransientConnectionException("pool timeout") }
        val w = DatabaseWriter(recorder.runner, true, quiet) { 20L }
        w.write("a", "A", emptyList()) {}
        w.write("b", "B", emptyList()) {}
        val start = System.nanoTime()
        w.shutdown(200)
        val elapsedMillis = (System.nanoTime() - start) / 1_000_000
        assertTrue(elapsedMillis < 4_000, "shutdown took $elapsedMillis ms")
        assertTrue(recorder.statements.isEmpty())
    }

    @Test
    fun `writes after shutdown run on the calling thread`() {
        val recorder = Recorder()
        val w = writer(recorder, async = true)
        w.shutdown()
        var cached = false
        w.write("x", "A", emptyList()) { cached = true }
        assertTrue(cached)
        assertEquals(listOf("A"), recorder.statements.toList())
        assertEquals(setOf(Thread.currentThread().name), recorder.threads.toSet())
    }

    @Test
    fun `shutdown twice is harmless`() {
        val w = writer(Recorder(), async = true)
        w.shutdown()
        w.shutdown()
    }

    @Test
    fun `parameters are read when the write is issued`() {
        val seen = Collections.synchronizedList(mutableListOf<List<Any?>>())
        val w = DatabaseWriter(StatementRunner { _, params -> seen.add(params.toList()) }, true, quiet) { 1L }
        val values = mutableListOf<Any?>("before", 1)
        w.write("x", "A", values) {}
        values[0] = "after"
        assertTrue(w.flush(5_000))
        assertEquals(listOf<Any?>("before", 1), seen.single())
        w.shutdown()
    }

    @Test
    fun `temporary and permanent errors are told apart`() {
        assertTrue(DatabaseWriter.isTransient(SQLException("[SQLITE_BUSY] The database file is locked (database is locked)")))
        assertTrue(DatabaseWriter.isTransient(SQLTransientConnectionException("HikariPool - Connection is not available")))
        assertTrue(DatabaseWriter.isTransient(SQLRecoverableException("Communications link failure")))
        assertTrue(DatabaseWriter.isTransient(SQLException("lost", "08S01")))
        assertTrue(DatabaseWriter.isTransient(SQLException("deadlock", "40001")))
        assertTrue(DatabaseWriter.isTransient(SQLException("lock wait timeout", "HY000", 1205)))
        assertTrue(DatabaseWriter.isTransient(RuntimeException("wrapped", SQLTransientConnectionException("inner"))))
        assertFalse(DatabaseWriter.isTransient(SQLIntegrityConstraintViolationException("Duplicate entry")))
        assertFalse(DatabaseWriter.isTransient(SQLException("syntax error", "42000", 1064)))
        assertFalse(DatabaseWriter.isTransient(IllegalStateException("no")))
    }

    @Test
    fun `retry delay grows and is capped`() {
        assertEquals(250L, defaultRetryDelayMillis(1))
        assertEquals(500L, defaultRetryDelayMillis(2))
        assertEquals(10_000L, defaultRetryDelayMillis(7))
        assertEquals(10_000L, defaultRetryDelayMillis(500))
        assertEquals(250L, defaultRetryDelayMillis(0))
    }
}
