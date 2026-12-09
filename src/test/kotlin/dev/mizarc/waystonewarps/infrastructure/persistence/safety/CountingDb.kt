package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.JdbcTestStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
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
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

/**
 * The MySQL code path on in-memory SQLite that counts every statement the repositories and the cleaner send (the same
 * idea as the private class in StatementBudgetTest). [bulkLoad] and [bulkOrphans] fill the tables without being counted.
 */
internal class CountingDb : Storage, AutoCloseable {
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

    fun player(n: Int): UUID = UUID(2L, n.toLong())
    fun warpId(n: Int): UUID = UUID(1L, n.toLong())
    val world: UUID = UUID(3L, 0L)

    /** [waystones] waystones (100 owners, one per chunk, named w<i>) with [perWarp] discoveries each. */
    fun bulkLoad(waystones: Int, perWarp: Int) {
        val t = inner.tables
        inner.executeBatch(
            "INSERT INTO ${t.warps} (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, block, accessLevel) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            (0 until waystones).map { i ->
                listOf(warpId(i).toString(), player(i % 100).toString(), "2026-03-04T05:06:07Z", "w$i", world.toString(),
                    (i % 100) * 16, 64, (i / 100) * 16, "LODESTONE", "STONE", "PUBLIC")
            }
        )
        if (perWarp == 0) return
        inner.executeBatch(
            "INSERT INTO ${t.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)",
            (0 until waystones).flatMap { i ->
                (0 until perWarp).map { j ->
                    listOf(warpId(i).toString(), player((i + j) % 100).toString(), "2026-01-01T00:00:00Z", "2026-01-02T00:00:00Z", j % 2)
                }
            }
        )
    }

    /** [count] discoveries of waystones that do not exist. */
    fun bulkOrphans(count: Int) {
        inner.executeBatch(
            "INSERT INTO ${inner.tables.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)",
            (0 until count).map { k -> listOf(UUID(9L, k.toLong()).toString(), player(k % 100).toString(), "2026-01-01T00:00:00Z", "2026-01-02T00:00:00Z", 0) }
        )
    }

    /** Row count of [table], not counted as a read. */
    fun rows(table: String): Int = inner.getFirstRow("SELECT COUNT(*) AS c FROM $table")?.getInt("c") ?: -1

    override fun sanitizeOrphans() = OrphanCleaner.run(connection, quietLogger)

    override fun close() = jdbc.close()
}
