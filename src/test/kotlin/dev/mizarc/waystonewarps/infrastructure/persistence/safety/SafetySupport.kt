package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SQLiteStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.DatabaseWriter
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.StatementRunner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.WriteStatement
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger
import kotlin.test.assertTrue

/** The longest any test waits for another thread. Only reached when something is broken. */
internal const val WAIT_MILLIS = 10_000L

/** `-Dww.repeat=N` (the nightly run) multiplies every loop count. */
internal fun repeatFactor(): Int = System.getProperty("ww.repeat")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

/** A logger that keeps what it was given, so a test can read the warnings. */
internal class LogCatcher {
    val messages: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
    val logger: Logger = Logger.getAnonymousLogger().apply {
        useParentHandlers = false
        level = Level.ALL
        addHandler(object : Handler() {
            override fun publish(record: LogRecord) { messages += "${record.level.name}: ${record.message}" }
            override fun flush() {}
            override fun close() {}
        })
    }
}

/**
 * A runner that stores the SQL text of every statement that was saved, in order. [failure] decides, from the SQL and
 * the attempt number, which throwable a statement throws. A batch is all or nothing like the real runners. The first
 * single statement after [armGate] stops until [release] is counted down, so the next writes pile up behind it.
 */
internal class ScriptedRunner(private val transactional: Boolean = true) : StatementRunner {
    val saved: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
    val attempts = ConcurrentHashMap<String, AtomicInteger>()
    @Volatile var failure: (String, Int) -> Throwable? = { _, _ -> null }
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    private val gateArmed = AtomicBoolean(false)

    fun armGate() = gateArmed.set(true)

    override fun supportsTransactions(): Boolean = transactional

    override fun run(sql: String, params: Array<out Any?>) {
        if (gateArmed.compareAndSet(true, false)) {
            entered.countDown()
            release.await(WAIT_MILLIS, TimeUnit.MILLISECONDS)
        }
        val attempt = attempts.getOrPut(sql) { AtomicInteger() }.incrementAndGet()
        failure(sql, attempt)?.let { throw it }
        saved += sql
    }

    override fun runBatch(statements: List<WriteStatement>) {
        for (statement in statements) failure(statement.sql, (attempts[statement.sql]?.get() ?: 0) + 1)?.let { throw it }
        for (statement in statements) saved += statement.sql
    }

    /** Writes [first] (held at the gate), then [rest] behind it, then lets the writer go. */
    fun pileUp(writer: DatabaseWriter, first: String, rest: List<String>) {
        armGate()
        writer.write("test", first, emptyList()) {}
        assertTrue(entered.await(WAIT_MILLIS, TimeUnit.MILLISECONDS), "the writer never reached the first statement")
        for (sql in rest) writer.write("test", sql, emptyList()) {}
        release.countDown()
    }
}

/** An async writer with a 1 ms (or chosen) retry delay that is always shut down afterwards. */
internal inline fun withWriter(
    runner: StatementRunner, logger: Logger = quietLogger, batchMax: Int = 200,
    noinline delay: (Int) -> Long = { 1L }, body: (DatabaseWriter) -> Unit
) {
    val writer = DatabaseWriter(runner, true, logger, batchMax = batchMax, retryDelayMillis = delay)
    try {
        body(writer)
    } finally {
        writer.shutdown(WAIT_MILLIS)
    }
}

/** A real database file left at schema [version] (migrations 0..[version] only), filled with [SchemaSeed] rows unless [seed] is false. */
internal inline fun withDatabaseAt(version: Int, seed: Boolean = true, body: (SqliteTestDb, SQLiteStorage) -> Unit) {
    val db = SqliteTestDb()
    try {
        val storage = db.open(SQLiteMigrations.all().take(version + 1))
        if (seed) SchemaSeed.seed(storage.connection)
        body(db, storage)
    } finally {
        db.close()
    }
}

/** Every table of [db] with its columns and all its rows, for "nothing changed" comparisons. */
internal fun snapshot(db: SqlDatabase): Map<String, Pair<List<String>, List<Map<String, String?>>>> =
    SchemaSeed.columnsOf(db).mapValues { (table, columns) -> columns to SchemaSeed.dump(db, table, columns) }
