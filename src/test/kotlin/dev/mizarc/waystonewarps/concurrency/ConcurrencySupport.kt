package dev.mizarc.waystonewarps.concurrency

import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Loop-count multiplier: the nightly run sets `-Dww.repeat=50` (see S8a); a normal run uses 1. */
internal val repeatFactor: Int = System.getProperty("ww.repeat")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

/**
 * Runs [body] on [threads] threads that all start at the same moment (a latch, no sleeping), waits for them with a
 * timeout, and fails when a thread threw or is still running (a deadlock). [body] gets its thread number.
 */
internal fun runConcurrently(threads: Int, body: (Int) -> Unit) {
    val ready = CountDownLatch(threads)
    val go = CountDownLatch(1)
    val errors = ConcurrentLinkedQueue<Throwable>()
    val workers = (0 until threads).map { index ->
        Thread {
            ready.countDown()
            go.await()
            try { body(index) } catch (t: Throwable) { errors.add(t) }
        }.also { it.isDaemon = true; it.start() }
    }
    assertTrue(ready.await(30, TimeUnit.SECONDS), "threads did not start")
    go.countDown()
    for (worker in workers) {
        worker.join(60_000)
        assertFalse(worker.isAlive, "a worker is still running after 60 s (deadlock?)")
    }
    errors.peek()?.let { throw AssertionError("a worker threw: $it", it) }
}

/** A thread-safe holder for a fake clock. */
internal class FakeClock(start: Long = 1_000_000L) {
    private val now = java.util.concurrent.atomic.AtomicLong(start)
    fun read(): Long = now.get()
    fun advance(millis: Long) { now.addAndGet(millis) }
}
