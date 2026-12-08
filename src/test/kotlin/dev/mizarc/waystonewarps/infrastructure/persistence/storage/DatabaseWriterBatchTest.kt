package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.sql.SQLException
import java.sql.SQLIntegrityConstraintViolationException
import java.sql.SQLTransientConnectionException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The batching rules of [DatabaseWriter]: what is grouped, what order it keeps, and what happens when a batch fails. */
class DatabaseWriterBatchTest {
    private val quiet: Logger = Logger.getLogger("DatabaseWriterBatchTest").also { it.useParentHandlers = false }

    /**
     * A runner that supports transactions and records what reached it as "one:X" (a statement on its own) or
     * "batch:[A, B]". The statement named FIRST holds the writer until [gate] opens, so the tests can queue statements
     * behind it and know they pile up.
     */
    private class BatchRecorder : StatementRunner {
        val events: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
        val batchSizes: MutableList<Int> = Collections.synchronizedList(mutableListOf<Int>())
        val started = CountDownLatch(1)
        val gate = CountDownLatch(1)
        var failBatch: (List<String>) -> Exception? = { null }
        var failOne: (String, Int) -> Exception? = { _, _ -> null }
        private val attempts = HashMap<String, Int>()

        override fun run(sql: String, params: Array<out Any?>) {
            if (sql == "FIRST") {
                started.countDown()
                gate.await()
            }
            val attempt = synchronized(attempts) { attempts.merge(sql, 1, Int::plus)!! }
            failOne(sql, attempt)?.let { throw it }
            events.add("one:$sql")
        }

        override fun supportsTransactions(): Boolean = true

        override fun runBatch(statements: List<WriteStatement>) {
            val names = statements.map { it.sql }
            failBatch(names)?.let { throw it }
            batchSizes.add(names.size)
            events.add("batch:$names")
        }

        /** Every saved statement in the order it reached the database, batches flattened. */
        fun saved(): List<String> = events.toList().flatMap { event ->
            if (event.startsWith("one:")) listOf(event.removePrefix("one:"))
            else event.removePrefix("batch:[").removeSuffix("]").split(", ")
        }
    }

    /** Holds the writer inside FIRST, queues [names] behind it, then lets it go. */
    private fun pileUp(recorder: BatchRecorder, writer: DatabaseWriter, names: List<String>) {
        writer.write("first", "FIRST", emptyList()) {}
        assertTrue(recorder.started.await(5, TimeUnit.SECONDS), "the writer never reached the first statement")
        names.forEach { writer.write(it, it, emptyList()) {} }
        recorder.gate.countDown()
    }

    @Test
    fun `statements that piled up are saved as one transaction in order`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        val names = (1..20).map { "S$it" }
        pileUp(recorder, writer, names)
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "batch:$names"), recorder.events.toList())
        assertEquals(1L, writer.batchesRun)
        assertEquals(21L, writer.statementsRun)
        assertEquals(0, writer.pendingCount)
        writer.shutdown()
    }

    @Test
    fun `an idle writer saves each statement on its own with no transaction`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        writer.write("a", "A", emptyList()) {}
        assertTrue(writer.flush(5_000))
        writer.write("b", "B", emptyList()) {}
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:A", "one:B"), recorder.events.toList())
        assertEquals(0L, writer.batchesRun)
        assertEquals(2L, writer.statementsRun)
        writer.shutdown()
    }

    @Test
    fun `a batch never holds more statements than the limit`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet, batchMax = 5) { 1L }
        val names = (1..12).map { "S$it" }
        pileUp(recorder, writer, names)
        assertTrue(writer.flush(5_000))
        assertEquals(listOf(5, 5, 2), recorder.batchSizes.toList())
        assertEquals(listOf("FIRST") + names, recorder.saved())
        writer.shutdown()
    }

    @Test
    fun `a failing batch is saved again one by one and only the bad statement is skipped`() {
        val recorder = BatchRecorder()
        recorder.failBatch = { names -> if ("BAD" in names) SQLException("rolled back") else null }
        recorder.failOne = { sql, _ -> if (sql == "BAD") SQLIntegrityConstraintViolationException("no") else null }
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        pileUp(recorder, writer, listOf("A", "BAD", "C", "D"))
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "one:A", "one:C", "one:D"), recorder.events.toList())
        assertEquals(0, writer.pendingCount)
        assertEquals("no", writer.lastErrorMessage)
        assertTrue(writer.lastErrorAt > 0)
        writer.shutdown()
    }

    @Test
    fun `a temporary failure inside a batch retries in order`() {
        val recorder = BatchRecorder()
        recorder.failBatch = { SQLTransientConnectionException("pool timeout") }
        // B fails twice with a busy database, then works
        recorder.failOne = { sql, attempt -> if (sql == "B" && attempt <= 2) SQLException("[SQLITE_BUSY] database is locked") else null }
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        pileUp(recorder, writer, listOf("A", "B", "C"))
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "one:A", "one:B", "one:C"), recorder.events.toList())
        writer.shutdown()
    }

    @Test
    fun `shutdown saves a queue larger than one batch in order`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        val names = (1..500).map { "S$it" }
        pileUp(recorder, writer, names)
        writer.shutdown(10_000)
        assertEquals(listOf("FIRST") + names, recorder.saved())
        assertEquals(listOf(200, 200, 100), recorder.batchSizes.toList())
    }

    @Test
    fun `a database that stays down leaves every queued statement accounted for at shutdown`() {
        val severe = Collections.synchronizedList(mutableListOf<String>())
        val logger = Logger.getLogger("DatabaseWriterBatchTest.down").also {
            it.useParentHandlers = false
            it.addHandler(object : Handler() {
                override fun publish(record: LogRecord) {
                    if (record.level == Level.SEVERE) severe.add(record.message)
                }
                override fun flush() {}
                override fun close() {}
            })
        }
        val down = object : StatementRunner {
            override fun run(sql: String, params: Array<out Any?>) {
                throw SQLTransientConnectionException("down")
            }
            override fun supportsTransactions(): Boolean = true
            override fun runBatch(statements: List<WriteStatement>) {
                throw SQLTransientConnectionException("down")
            }
        }
        val writer = DatabaseWriter(down, true, logger) { 20L }
        listOf("A", "B", "C").forEach { writer.write(it, it, emptyList()) {} }
        writer.shutdown(200)
        // However the three were split between a batch, a retry and the queue, none may be forgotten
        assertTrue(severe.any { it.startsWith("3 database write(s) could not be saved before shutdown") }, severe.toString())
    }

    @Test
    fun `a runner without transactions is never given a batch`() {
        val saved = Collections.synchronizedList(mutableListOf<String>())
        val started = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val plain = object : StatementRunner {
            override fun run(sql: String, params: Array<out Any?>) {
                if (sql == "FIRST") {
                    started.countDown()
                    gate.await()
                }
                saved.add(sql)
            }
            override fun runBatch(statements: List<WriteStatement>) {
                throw AssertionError("a batch was started")
            }
        }
        val writer = DatabaseWriter(plain, true, quiet) { 1L }
        writer.write("first", "FIRST", emptyList()) {}
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val names = (1..30).map { "S$it" }
        names.forEach { writer.write(it, it, emptyList()) {} }
        gate.countDown()
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("FIRST") + names, saved.toList())
        assertEquals(0L, writer.batchesRun)
        writer.shutdown()
    }

    // ---- beforeBatch hook (the usage counters ride along in a batch) ----

    /** Returns [names] as statements the first time it is asked and nothing afterwards. */
    private fun hookOnce(vararg names: String): () -> List<WriteStatement> {
        var used = false
        return {
            if (used) {
                emptyList()
            } else {
                used = true
                names.map { WriteStatement(it, emptyArray<Any?>()) }
            }
        }
    }

    /** Holds the writer inside FIRST, installs [hook] while it waits, queues [names] behind it, then lets it go. */
    private fun pileUpWithHook(recorder: BatchRecorder, writer: DatabaseWriter, hook: () -> List<WriteStatement>, names: List<String>) {
        writer.write("first", "FIRST", emptyList()) {}
        assertTrue(recorder.started.await(5, TimeUnit.SECONDS), "the writer never reached the first statement")
        // The hook is read again for every round of the writer, so from here on it is asked before the next batch
        writer.beforeBatch = hook
        names.forEach { writer.write(it, it, emptyList()) {} }
        recorder.gate.countDown()
    }

    @Test
    fun `hook statements join the batch after the queued ones in one transaction`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        pileUpWithHook(recorder, writer, hookOnce("H1", "H2"), listOf("A", "B", "C"))
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "batch:[A, B, C, H1, H2]"), recorder.events.toList())
        assertEquals(0, writer.pendingCount)
        assertEquals(1L, writer.batchesRun)
        assertEquals(6L, writer.statementsRun)
        writer.shutdown()
    }

    @Test
    fun `a lone statement is saved together with the hook statements`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        writer.beforeBatch = hookOnce("H1")
        writer.write("a", "A", emptyList()) {}
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("batch:[A, H1]"), recorder.events.toList())
        assertEquals(0, writer.pendingCount)
        writer.shutdown()
    }

    @Test
    fun `a hook that throws is ignored and the queued statements are still saved`() {
        val recorder = BatchRecorder()
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        val broken: () -> List<WriteStatement> = { throw IllegalStateException("boom") }
        pileUpWithHook(recorder, writer, broken, listOf("A", "B", "C"))
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "batch:[A, B, C]"), recorder.events.toList())
        assertEquals(0, writer.pendingCount)
        writer.shutdown()
    }

    @Test
    fun `a hook statement that fails for good only skips itself`() {
        val recorder = BatchRecorder()
        recorder.failBatch = { names -> if ("H2" in names) SQLException("rolled back") else null }
        recorder.failOne = { sql, _ -> if (sql == "H2") SQLIntegrityConstraintViolationException("no") else null }
        val writer = DatabaseWriter(recorder, true, quiet) { 1L }
        pileUpWithHook(recorder, writer, hookOnce("H1", "H2", "H3"), listOf("A"))
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("one:FIRST", "one:A", "one:H1", "one:H3"), recorder.events.toList())
        assertEquals(0, writer.pendingCount)
        writer.shutdown()
    }

    @Test
    fun `the hook is never asked when the writer does not batch`() {
        val saved = Collections.synchronizedList(mutableListOf<String>())
        val plain = StatementRunner { sql, _ -> saved.add(sql) }
        val calls = java.util.concurrent.atomic.AtomicInteger(0)
        val writer = DatabaseWriter(plain, true, quiet) { 1L }
        writer.beforeBatch = {
            calls.incrementAndGet()
            listOf(WriteStatement("H1", emptyArray<Any?>()))
        }
        listOf("A", "B", "C").forEach { writer.write(it, it, emptyList()) {} }
        assertTrue(writer.flush(5_000))
        assertEquals(listOf("A", "B", "C"), saved.toList())
        assertEquals(0, calls.get())
        writer.shutdown()
    }
}
