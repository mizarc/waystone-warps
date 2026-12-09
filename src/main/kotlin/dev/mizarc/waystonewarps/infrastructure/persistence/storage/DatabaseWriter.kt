package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.sql.SQLException
import java.sql.SQLRecoverableException
import java.sql.SQLTimeoutException
import java.sql.SQLTransientException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Level
import java.util.logging.Logger

/** One INSERT, UPDATE or DELETE with its parameters. */
class WriteStatement(val sql: String, val params: Array<out Any?>)

/** Runs INSERT, UPDATE or DELETE statements. Throws when a statement fails. */
fun interface StatementRunner {
    fun run(sql: String, params: Array<out Any?>)

    /**
     * True when [runBatch] is all-or-nothing. The writer groups waiting statements into one transaction only when
     * this is true; otherwise it saves them one at a time, exactly as it did before batching existed.
     */
    fun supportsTransactions(): Boolean = false

    /**
     * Runs [statements] in order as ONE transaction: all of them are saved, or, when this throws, none of them (the
     * transaction is rolled back). Only called when [supportsTransactions] is true. This default is NOT atomic.
     */
    fun runBatch(statements: List<WriteStatement>) {
        for (statement in statements) run(statement.sql, statement.params)
    }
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
 * Batching: when the [runner] supports transactions, everything that piled up in the queue while the previous write
 * ran (at most [batchMax] statements) is saved as ONE transaction, which is one disk sync instead of one per statement.
 * Nothing waits for a batch to fill: an idle server still saves each write on its own, straight away. If a batch
 * fails, it was rolled back as a whole, and its statements are saved again one by one with the retry and skip rules
 * above, so a bad statement still only skips itself and the order stays the same.
 *
 * [shutdown] waits for the queue to empty. Writes issued after it run on the calling thread.
 */
class DatabaseWriter(
    private val runner: StatementRunner,
    val async: Boolean,
    private val logger: Logger = Logger.getLogger("WaystoneWarps"),
    private val batchMax: Int = DEFAULT_BATCH_MAX,
    // Keep this LAST: tests pass it as a trailing lambda
    private val retryDelayMillis: (Int) -> Long = { attempt -> defaultRetryDelayMillis(attempt) },
) {
    private class Task(val description: String, val sql: String, val params: Array<out Any?>)

    private val queue = LinkedBlockingQueue<Task>()
    private val pending = AtomicInteger(0)
    @Volatile private var stopRequested = false
    @Volatile private var closed = false
    /** The task a retry was interrupted on, plus the tasks of its batch that had not run yet, in order. */
    @Volatile private var unfinished: List<Task> = emptyList()
    /** How long the last save took (one batch, or one statement on its own), in milliseconds. */
    @Volatile var lastBatchMillis: Long = 0
        private set

    /** When the last failed statement happened (epoch milliseconds, temporary or permanent), 0 if none. */
    @Volatile var lastErrorAt: Long = 0
        private set

    /** The message of that failure. */
    @Volatile var lastErrorMessage: String? = null
        private set

    private val batching = async && batchMax > 1 && runner.supportsTransactions()

    /**
     * Asked right before the writer runs, when it batches: returns extra statements to save together with what is
     * queued (the usage counters use this to ride along in a transaction that happens anyway). They run AFTER the
     * queued statements, in one transaction with them. It runs on the writer thread, so it must be quick and must not
     * call [write]. A hook that throws is ignored: it can never stop the writer. Never called when the writer does not
     * batch.
     */
    @Volatile var beforeBatch: (() -> List<WriteStatement>)? = null
    @Volatile private var hookFailureLogged = false
    private val batches = AtomicLong(0)
    private val statements = AtomicLong(0)
    // Everything the worker thread reads must be declared above this line: the thread starts right here
    private val worker: Thread? =
        if (async) Thread(Runnable { runWorker() }, "Waystones-DB-Writer").also { it.isDaemon = true; it.start() } else null

    /** Writes still waiting or running. */
    val pendingCount: Int get() = pending.get()

    /** Batches (transactions of two or more statements) saved so far. */
    val batchesRun: Long get() = batches.get()

    /** Statements saved so far by the writer thread, inside a batch or on their own. */
    val statementsRun: Long get() = statements.get()

        private val enqueueLock = Any()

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
        val task = Task(description, sql, values)
        // Cache update and enqueue are one step, so two threads writing the same key leave memory and database on the same write
        synchronized(enqueueLock) {
            updateCache()
            pending.incrementAndGet()
            queue.add(task)
        }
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
        left.addAll(unfinished)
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
            val first: Task? = try {
                queue.poll(POLL_MILLIS, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                null
            }
            if (first == null) continue
            val tasks = ArrayList<Task>(1)
            tasks.add(first)
            if (batching) {
                // Whatever piled up while the previous write ran goes into the same transaction, in queue order
                queue.drainTo(tasks, batchMax - 1)
                addHookTasks(tasks)
            }
            if (!process(tasks)) return
        }
    }

    /**
     * Adds what [beforeBatch] returns to [tasks]. They are counted as pending BEFORE they run, so [pendingCount],
     * [flush], the shutdown message and [unfinished] account for them like for any queued statement.
     */
    private fun addHookTasks(tasks: MutableList<Task>) {
        val hook = beforeBatch ?: return
        val extra = try {
            hook()
        } catch (e: Throwable) {
            // Once is enough: a hook that fails fails every time
            if (!hookFailureLogged) {
                hookFailureLogged = true
                logger.log(Level.WARNING, "A database writer hook failed and is ignored: ${e.message}", e)
            }
            return
        }
        if (extra.isEmpty()) return
        pending.addAndGet(extra.size)
        for (statement in extra) tasks.add(Task("batch hook", statement.sql, statement.params))
    }

    /** True when every task is done. False when shutdown stopped a retry; the rest is then kept in [unfinished]. */
    private fun process(tasks: List<Task>): Boolean {
        if (tasks.size > 1 && saveAsBatch(tasks)) return true
        for ((index, task) in tasks.withIndex()) {
            val finished = try {
                execute(task)
            } catch (e: Throwable) {
                logger.log(Level.SEVERE, "Database write failed unexpectedly and was skipped (${task.description}).", e)
                recordError(e.message)
                true
            }
            if (finished) {
                pending.decrementAndGet()
            } else {
                unfinished = tasks.subList(index, tasks.size).toList()
                return false
            }
        }
        return true
    }

    /**
     * Saves [tasks] as one transaction. True when it was committed. False when it failed: the runner rolled it back,
     * so nothing was kept and the caller saves the same tasks one by one (which logs, retries or skips each as usual).
     */
    private fun saveAsBatch(tasks: List<Task>): Boolean {
        val started = System.nanoTime()
        try {
            runner.runBatch(tasks.map { WriteStatement(it.sql, it.params) })
        } catch (e: Throwable) {
            logger.log(Level.FINE, "A batch of ${tasks.size} database writes failed (${e.message}); saving them one by one.")
            return false
        }
        lastBatchMillis = (System.nanoTime() - started) / 1_000_000L
        batches.incrementAndGet()
        statements.addAndGet(tasks.size.toLong())
        pending.addAndGet(-tasks.size)
        return true
    }

    /** True when the task is done (saved, or skipped for good). False when shutdown stopped it during a retry. */
    private fun execute(task: Task): Boolean {
        var attempt = 0
        while (true) {
            val started = System.nanoTime()
            try {
                runner.run(task.sql, task.params)
                lastBatchMillis = (System.nanoTime() - started) / 1_000_000L
                statements.incrementAndGet()
                if (attempt > 0) logger.info("Database write succeeded after $attempt retries (${task.description}).")
                return true
            } catch (e: Exception) {
                recordError(e.message)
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

    private fun recordError(message: String?) {
        lastErrorMessage = message
        lastErrorAt = System.currentTimeMillis()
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

        /** The most statements saved in one transaction. */
        const val DEFAULT_BATCH_MAX = 200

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
