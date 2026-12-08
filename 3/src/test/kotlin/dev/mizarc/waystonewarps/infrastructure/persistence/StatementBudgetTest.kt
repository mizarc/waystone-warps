package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.ConnectionDatabase
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.DatabaseWriter
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Jdbc
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlSchema
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.OrphanCleaner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDialect
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlRow
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.StatementRunner
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Tables
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The MySQL code path on in-memory SQLite (like [JdbcTestStorage]) that counts every statement it sends. */
private class CountingStorage : Storage, AutoCloseable {
    var reads = 0
    var writes = 0
    private val jdbc: Connection = DriverManager.getConnection("jdbc:sqlite::memory:")
    private val inner = ConnectionDatabase(jdbc, Tables("ww_"), SqlDialect.SQLITE)

    override val connection: SqlDatabase = object : SqlDatabase by inner {
        override fun getResults(sql: String, vararg params: Any?): List<SqlRow> { reads++; return inner.getResults(sql, *params) }
        override fun getFirstRow(sql: String, vararg params: Any?): SqlRow? { reads++; return inner.getFirstRow(sql, *params) }
        override fun executeUpdate(sql: String, vararg params: Any?): Int { writes++; return inner.executeUpdate(sql, *params) }
        override fun executeBatch(sql: String, rows: List<List<Any?>>): Int { writes++; return inner.executeBatch(sql, rows) }
    }
    override val writer = DatabaseWriter(StatementRunner { sql, params -> writes++; Jdbc.update(jdbc, sql, params) }, false, quietLogger)

    init {
        for (sql in MySqlSchema.baselineStatements(inner.tables)) jdbc.createStatement().use { it.execute(JdbcTestStorage.toSqlite(sql)) }
        for (migration in MySqlMigrations.all()) migration.migrate(inner)
    }

    override fun sanitizeOrphans() = OrphanCleaner.run(inner, quietLogger)
    override fun close() = jdbc.close()
}

/**
 * Catches the slow-database mistakes that only show with many rows: a query per row at startup (N+1), a query on every
 * lookup although everything is meant to be cached, or a write that costs more statements the more waystones exist.
 * It compares counts between small and large data sets, so it needs no hard-coded numbers.
 */
class StatementBudgetTest {
    private fun fill(s: CountingStorage, waystones: Int) {
        val warps = WarpRepositorySQLite(s)
        val discoveries = DiscoveryRepositorySQLite(s)
        for (i in 1..waystones) {
            val warp = simpleWarp("w$i", x = i)
            warps.add(warp)
            discoveries.add(Discovery(warp.id, UUID.randomUUID(), Instant.now()))
        }
    }

    private fun startupReads(waystones: Int): Int = CountingStorage().use { s ->
        fill(s, waystones)
        s.reads = 0
        WarpRepositorySQLite(s)
        DiscoveryRepositorySQLite(s)
        s.reads
    }

    @Test
    fun startupReadsDoNotGrowWithTheNumberOfRows() {
        val small = startupReads(5)
        assertTrue(small > 0, "the repositories read nothing at startup, the counter is probably broken")
        assertEquals(small, startupReads(150), "startup runs more queries when there are more rows (a query per row?)")
    }

    @Test
    fun lookupsAfterStartupNeverTouchTheDatabase() {
        CountingStorage().use { s ->
            fill(s, 30)
            val warps = WarpRepositorySQLite(s)
            val discoveries = DiscoveryRepositorySQLite(s)
            val all = warps.getAll()
            s.reads = 0
            for (warp in all) {
                warps.getById(warp.id)
                warps.getByPlayer(warp.playerId)
                discoveries.getByWarp(warp.id)
            }
            warps.getAll()
            assertEquals(0, s.reads, "a lookup went to the database although the data is cached")
        }
    }

    @Test
    fun everyAddedWaystoneCostsTheSameNumberOfWrites() {
        fun writesFor(waystones: Int): Int = CountingStorage().use { s ->
            s.writes = 0
            val warps = WarpRepositorySQLite(s)
            for (i in 1..waystones) warps.add(simpleWarp("w$i", x = i))
            s.writes
        }
        val one = writesFor(1)
        assertTrue(one >= 1, "adding a waystone wrote nothing, the counter is probably broken")
        assertEquals(one * 40, writesFor(40), "the cost of adding a waystone changes with how many already exist")
    }
}
