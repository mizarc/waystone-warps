package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.sql.SQLException
import java.sql.SQLRecoverableException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Level
import java.util.logging.Logger

/** Runs one INSERT, UPDATE or DELETE. Throws when the statement fails. */
fun interface StatementRunner {
    fun run(sql: String, params: Array<out Any?>)
}

/**
 * Every database write goes through here.
 *
 * Reads never touch the database (the repositories keep everything in memory), so only writes matter for speed. With
 * [async] on, a write updates the in-memory copy straight away and the statement is queued for one dedicated thread,
 * so a region thread (Folia) or the main thread (Paper) never waits for the disk or the network. The queue is
 * first-in first-out, so statements reach the database in the order they were issued.
 *
 * With [async] off, a write runs on the calling thread, database first and memory second, and a failure is thrown
 * to the caller. This is how the plugin behaved before the writer existed.
 *
 * Failures on the writer thread:
 * - Temporary ones (the database is busy or locked, the connection dropped, a deadlock) are retried with a growing
 *   delay until they work. Later writes wait behind them, which keeps the order.
 * - Permanent ones (a constraint, a bad statement) are logged at SEVERE with the statement and skipped, so one bad
 *   statement can never block the ones behind it.
 *
 * [shutdown] waits for the queue to empty. Writes issued after it run on the calling thread.
 */
class DatabaseWriter(
    private val runner: StatementRunner,
    val async: Boolean,
    private val logger: Logger = Logger.getLogger("WaystoneWarps"),
    private val retryDelayMillis: (Int) -> Long = { attempt -> defaultRetryDelayMillis(attempt) },
) {
    private class Task(val description: String, val sql: String, val params: Array<out Any?>)

    private val queue = LinkedBlockingQueue<Task>()
    private val pending = AtomicInteger(0)
    @Volatile private var stopRequested = false
    @Volatile private var closed = false
    @Volatile private var unfinished: Task? = null
    private val worker: Thread? =
        if (async) Thread(Runnable { runWorker() }, "Waystones-DB-Writer").also { it.isDaemon = true; it.start() } else null

    /** Writes still waiting or running. */
    val pendingCount: Int get() = pending.get()

    /**
     * Saves one statement and applies [updateCache] to the in-memory copy.
     *
     * [params] are read now, so the caller may change its objects afterwards. [description] only appears in log
     * messages. Async: [updateCache] runs first and the statement is queued, so a database failure never reaches the
     * caller. Sync: the statement runs first, and if it throws, [updateCache] does not run.
     */
    fun write(description: String, sql: String, params: List<Any?>, updateCache: () -> Unit) {
        val values = params.toTypedArray()
        if (!async || closed) {
            runner.run(sql, values)
            updateCache()
            return
        }
        updateCache()
        val task = Task(description, sql, values)
        pending.incrementAndGet()
        queue.add(task)
        // The writer closed while this was being queued, so nothing will ever take it from the queue
        if (closed && queue.remove(task)) {
            try {
                runner.run(sql, values)
            } finally {
                pending.decrementAndGet()
            }
        }
    }

    /** Waits until every queued write has finished. Returns false if [timeoutMillis] passed first. */
    fun flush(timeoutMillis: Long): Boolean {
        if (!async) return true
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000L
        while (pending.get() > 0) {
            if (System.nanoTime() >= deadline) return false
            try {
                Thread.sleep(5)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                return pending.get() == 0
            }
        }
        return true
    }

    /**
     * Finishes the queue (up to [timeoutMillis]), then stops the writer thread. Writes that could not be saved in
     * time are logged one by one at SEVERE so they can be repeated by hand. Safe to call more than once.
     */
    fun shutdown(timeoutMillis: Long = DEFAULT_SHUTDOWN_WAIT_MILLIS) {
        if (!async || closed) return
        val drained = flush(timeoutMillis)
        stopRequested = true
        worker?.interrupt()
        try {
            worker?.join(JOIN_MILLIS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        closed = true

        val left = ArrayList<Task>()
        unfinished?.let { left.add(it) }
        queue.drainTo(left)
        if (left.isEmpty()) return
        if (drained) {
            // Queued after the queue ran empty, while shutting down: still worth saving, in order
            for (task in left) {
                try {
                    runner.run(task.sql, task.params)
                } catch (e: Exception) {
                    logLost(task, e)
                }
            }
        } else {
            logger.severe("${left.size} database write(s) could not be saved before shutdown. They are listed below.")
            for (task in left.take(LOST_LOG_LIMIT)) logLost(task, null)
            if (left.size > LOST_LOG_LIMIT) logger.severe("... and ${left.size - LOST_LOG_LIMIT} more.")
        }
    }

    private fun runWorker() {
        while (!stopRequested) {
            val task: Task? = try {
                queue.poll(POLL_MILLIS, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                null
            }
            if (task == null) continue
            val finished = try {
                execute(task)
            } catch (e: Throwable) {
                logger.log(Level.SEVERE, "Database write failed unexpectedly and was skipped (${task.description}).", e)
                true
            }
            if (finished) {
                pending.decrementAndGet()
            } else {
                unfinished = task
                return
            }
        }
    }

    /** True when the task is done (saved, or skipped for good). False when shutdown stopped it during a retry. */
    private fun execute(task: Task): Boolean {
        var attempt = 0
        while (true) {
            try {
                runner.run(task.sql, task.params)
                if (attempt > 0) logger.info("Database write succeeded after $attempt retries (${task.description}).")
                return true
            } catch (e: Exception) {
                if (!isTransient(e)) {
                    logger.log(Level.SEVERE, "Database write failed and was skipped (${task.description}): ${e.message}", e)
                    return true
                }
                attempt++
                if (attempt == 1 || attempt % 10 == 0) {
                    logger.warning("Database write failed, retrying (attempt $attempt, ${task.description}): ${e.message}")
                }
                if (stopRequested) return false
                try {
                    Thread.sleep(retryDelayMillis(attempt))
                } catch (interrupted: InterruptedException) {
                    return false
                }
            }
        }
    }

    private fun logLost(task: Task, cause: Throwable?) {
        val reason = if (cause != null) " (${cause.message})" else ""
        logger.severe("Lost database write${reason}: ${task.description} | ${task.sql} | ${task.params.contentToString()}")
    }

    companion object {
        private const val POLL_MILLIS = 250L
        private const val JOIN_MILLIS = 2000L
        private const val LOST_LOG_LIMIT = 200
        const val DEFAULT_SHUTDOWN_WAIT_MILLIS = 15_000L

        /**
         * True for failures that can pass by themselves: busy or locked database, dropped connection, timeout,
         * deadlock, exhausted pool. Looks through the whole cause chain, because the pool and the driver wrap errors.
         */
        internal fun isTransient(error: Throwable): Boolean {
            var cause: Throwable? = error
            var depth = 0
            while (cause != null && depth < 10) {
                if (cause is SQLTransientException || cause is SQLRecoverableException || cause is SQLTimeoutException) {
                    return true
                }
                if (cause is SQLException) {
                    val state = cause.sqlState
                    // 08xxx: connection problem. 40001: deadlock or serialization failure
                    if (state != null && (state.startsWith("08") || state == "40001")) return true
                    // MySQL: 1205 lock wait timeout, 1213 deadlock, 2006 server gone away, 2013 connection lost
                    if (cause.errorCode == 1205 || cause.errorCode == 1213 ||
                        cause.errorCode == 2006 || cause.errorCode == 2013) return true
                }
                val message = cause.message?.lowercase()
                if (message != null && (message.contains("database is locked") || message.contains("sqlite_busy") ||
                            message.contains("database table is locked"))) return true
                cause = cause.cause
                depth++
            }
            return false
        }
    }
}

/** 250 ms, doubling each attempt, never more than 10 s. */
internal fun defaultRetryDelayMillis(attempt: Int): Long {
    val shift = minOf(maxOf(attempt - 1, 0), 6)
    return minOf(250L shl shift, 10_000L)
}
