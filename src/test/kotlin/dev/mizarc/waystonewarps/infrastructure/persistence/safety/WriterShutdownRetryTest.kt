package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.storage.defaultRetryDelayMillis
import java.sql.SQLTransientConnectionException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Retries keep the order, shutdown never hangs and says what was lost, and threads cannot reorder their own writes. */
class WriterShutdownRetryTest {
    @Test
    fun aTemporaryErrorIsRetriedWithTheInjectedDelayAndNothingOvertakesIt() {
        val runner = ScriptedRunner()
        runner.failure = { sql, attempt -> if (sql == "U2" && attempt <= 2) SQLTransientConnectionException("busy") else null }
        val delays = Collections.synchronizedList(mutableListOf<Int>())
        withWriter(runner, delay = { attempt -> delays += attempt; 1L }) { writer ->
            runner.pileUp(writer, "GATE", listOf("U1", "U2", "U3"))
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals(listOf("GATE", "U1", "U2", "U3"), runner.saved.toList())
            assertEquals(listOf(1, 2), delays.toList(), "the injected delay was not asked once per failed attempt")
        }
    }

    @Test
    fun retryDelayDoublesFromAQuarterSecondAndStopsAtTenSeconds() {
        val expected = listOf(250L, 500L, 1000L, 2000L, 4000L, 8000L, 10_000L, 10_000L)
        assertEquals(expected, (1..8).map { defaultRetryDelayMillis(it) })
        assertEquals(250L, defaultRetryDelayMillis(0))
        assertEquals(10_000L, defaultRetryDelayMillis(Int.MAX_VALUE))
    }

    @Test
    fun shutdownWithABigQueueSavesEveryStatementInOrder() {
        val runner = ScriptedRunner()
        val names = (1..2000 * repeatFactor()).map { "S$it" }
        withWriter(runner, batchMax = 50) { writer ->
            runner.pileUp(writer, "GATE", names)
            writer.shutdown(WAIT_MILLIS)
            assertEquals(listOf("GATE") + names, runner.saved.toList())
            assertEquals(0, writer.pendingCount)
        }
    }

    @Test
    fun shutdownDuringAStuckRetryReturnsAndReportsEveryUnsavedWrite() {
        val log = LogCatcher()
        val runner = ScriptedRunner(transactional = false)
        runner.failure = { sql, _ -> if (sql == "STUCK") SQLTransientConnectionException("down") else null }
        withWriter(runner, logger = log.logger, delay = { 5L }) { writer ->
            for (sql in listOf("STUCK", "A1", "A2")) writer.write("test", sql, emptyList()) {}
            val stopper = thread { writer.shutdown(200) }
            stopper.join(WAIT_MILLIS)
            assertFalse(stopper.isAlive, "shutdown did not end within its timeout")
            assertTrue(log.messages.any { "3 database write(s) could not be saved" in it }, log.messages.toString())
            assertEquals(3, log.messages.count { "Lost database write" in it }, log.messages.toString())
            assertTrue(log.messages.any { "Lost database write" in it && "STUCK" in it }, "the stuck statement is not listed")
            assertTrue(runner.saved.isEmpty(), "statements behind a stuck one must not jump ahead of it")
        }
    }

    @Test
    fun flushIsFalseWhileAWriteIsHeldAndTrueOnceItIsSaved() {
        val runner = ScriptedRunner()
        withWriter(runner) { writer ->
            runner.armGate()
            writer.write("test", "GATE", emptyList()) {}
            assertTrue(runner.entered.await(WAIT_MILLIS, TimeUnit.MILLISECONDS))
            assertFalse(writer.flush(20), "flush said done while a write was still running")
            runner.release.countDown()
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals(listOf("GATE"), runner.saved.toList())
        }
    }

    @Test
    fun eachProducerThreadsWritesReachTheDatabaseInTheOrderItMadeThem() {
        val producers = 4
        val each = 250 * repeatFactor()
        val runner = ScriptedRunner()
        withWriter(runner) { writer ->
            val start = CountDownLatch(1)
            val threads = (0 until producers).map { p ->
                thread {
                    start.await(WAIT_MILLIS, TimeUnit.MILLISECONDS)
                    for (i in 0 until each) writer.write("test", "P$p:$i", emptyList()) {}
                }
            }
            start.countDown()
            threads.forEach { it.join(WAIT_MILLIS) }
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals(producers * each, runner.saved.size)
            for (p in 0 until producers) {
                val mine = runner.saved.filter { it.startsWith("P$p:") }.map { it.substringAfter(':').toInt() }
                assertEquals((0 until each).toList(), mine, "producer $p was reordered")
            }
        }
    }

    @Test
    fun memoryAndDatabaseEndWithTheSameLastWriteWhenTwoThreadsWriteTheSameKey() {
        val runner = ScriptedRunner()
        val cache = AtomicReference("")
        withWriter(runner) { writer ->
            val aCached = CountDownLatch(1)
            val bQueued = CountDownLatch(1)
            val a = thread {
                writer.write("a", "UPDATE A", emptyList()) {
                    cache.set("A")
                    aCached.countDown()
                    bQueued.await(500, TimeUnit.MILLISECONDS)
                }
            }
            assertTrue(aCached.await(WAIT_MILLIS, TimeUnit.MILLISECONDS))
            writer.write("b", "UPDATE B", emptyList()) { cache.set("B") }
            bQueued.countDown()
            a.join(WAIT_MILLIS)
            assertTrue(writer.flush(WAIT_MILLIS))
            assertEquals("UPDATE ${cache.get()}", runner.saved.last(), "memory holds ${cache.get()} but the database ends with another write")
        }
    }
}
