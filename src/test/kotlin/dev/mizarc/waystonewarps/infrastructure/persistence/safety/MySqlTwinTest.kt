package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.RealMySql
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** The MySQL twin of the schema tests. Skipped without WW_TEST_MYSQL_HOST (the CI workflow sets it). */
class MySqlTwinTest {
    private val latest = SQLiteMigrations.all().maxOf { it.toVersion }
    private val id = SchemaSeed::id

    private fun version(sql: SqlDatabase): Int? = sql.getFirstRow("SELECT version FROM ${sql.tables.schemaVersion}")?.getInt("version")

    /** Starts the plugin's MySQL storage again on the tables of [opened], the way the next server start does. */
    private inline fun reopen(opened: RealMySql.Opened, body: (SqlDatabase) -> Unit) {
        val folder = Files.createTempDirectory("ww-mysql-again").toFile()
        val second = MySqlStorage.open(RealMySql.settings(opened.prefix), folder, quietLogger, false)
        try {
            body(second.connection)
        } finally {
            second.shutdown()
            folder.deleteRecursively()
        }
    }

    @Test
    fun aRealServerEndsAtTheSameLatestVersionAsSqlite() {
        RealMySql.open().use { opened -> assertEquals(latest, version(opened.storage.connection)) }
    }

    @Test
    fun reopeningARealServerKeepsBigNumbersAndTheVersion() {
        RealMySql.open().use { opened ->
            val t = opened.storage.connection.tables
            opened.storage.connection.executeUpdate(
                "INSERT INTO ${t.warpUsage} (warpId, teleports, lastUsed) VALUES (?, ?, ?)", id(1), 5_000_000_000L, 1_790_000_000_000L
            )
            reopen(opened) { sql ->
                assertEquals(latest, version(sql))
                val row = sql.getFirstRow("SELECT teleports AS t, lastUsed AS l FROM ${t.warpUsage}")!!
                assertEquals(5_000_000_000L, row.getLong("t"))
                assertEquals(1_790_000_000_000L, row.getLong("l"))
            }
        }
    }

    @Test
    fun aRealServerAtTheBaselineVersionUpgradesAndKeepsItsRows() {
        RealMySql.open().use { opened ->
            val sql = opened.storage.connection
            val t = sql.tables
            val newer = listOf(t.auditLog, t.deletedWarps, t.warpUsage, t.playerUsage, t.warpPlayerUsage)
            for (table in newer) sql.executeUpdate("DROP TABLE $table")
            sql.executeUpdate("ALTER TABLE ${t.warpCoOwners} DROP COLUMN permissions")
            sql.executeUpdate("UPDATE ${t.schemaVersion} SET version = 8")
            sql.executeUpdate(
                "INSERT INTO ${t.warps} (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id(1), id(2), "2026-01-01T00:00:00Z", "Home's \"base\"", id(3), -5, 64, 7
            )
            sql.executeUpdate("INSERT INTO ${t.warpCoOwners} (warpId, playerId) VALUES (?, ?)", id(1), id(4))

            reopen(opened) { upgraded ->
                assertEquals(latest, version(upgraded))
                assertEquals("Home's \"base\"", upgraded.getFirstRow("SELECT name FROM ${t.warps}")?.getString("name"))
                assertEquals(127, upgraded.getFirstRow("SELECT permissions AS p FROM ${t.warpCoOwners}")?.getInt("p"))
                for (table in newer) assertEquals(0, upgraded.getFirstRow("SELECT COUNT(*) AS c FROM $table")?.getInt("c"), table)
            }
        }
    }
}
