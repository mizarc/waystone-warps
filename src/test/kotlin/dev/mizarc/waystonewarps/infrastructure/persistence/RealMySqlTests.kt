package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlSettings
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Tables
import org.junit.jupiter.api.Assumptions
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A real MySQL or MariaDB server for the tests that need one. Set `WW_TEST_MYSQL_HOST` to turn them on (the CI workflow
 * starts a MySQL service and sets it). Optional: `WW_TEST_MYSQL_PORT` (3306), `WW_TEST_MYSQL_DATABASE`
 * (waystones_test), `WW_TEST_MYSQL_USER` (root), `WW_TEST_MYSQL_PASSWORD` and `WW_TEST_MYSQL_DRIVER` (AUTO).
 * Without the host the tests are skipped, so a normal `./gradlew test` needs no server. Every test works in its own
 * random table prefix and drops its tables afterwards.
 */
internal object RealMySql {
    class Opened(val storage: MySqlStorage, val prefix: String, private val folder: File) : AutoCloseable {
        override fun close() {
            val db = storage.connection
            for (table in allTables(db.tables)) runCatching { db.executeUpdate("DROP TABLE IF EXISTS $table") }
            storage.shutdown()
            folder.deleteRecursively()
        }
    }

    fun allTables(t: Tables) = listOf(
        t.warps, t.discoveries, t.whitelist, t.warpGroups, t.warpCoOwners, t.notificationWarps, t.notificationModes,
        t.auditLog, t.deletedWarps, t.warpUsage, t.playerUsage, t.warpPlayerUsage, t.schemaVersion
    )

    fun newPrefix(): String = "wwt" + UUID.randomUUID().toString().replace("-", "").take(12) + "_"

    fun settings(prefix: String): MySqlSettings {
        val host = System.getenv("WW_TEST_MYSQL_HOST")
        Assumptions.assumeTrue(!host.isNullOrBlank(), "no MySQL or MariaDB server: set WW_TEST_MYSQL_HOST to run this test")
        return MySqlSettings.create(
            host, System.getenv("WW_TEST_MYSQL_PORT")?.toIntOrNull() ?: 3306,
            System.getenv("WW_TEST_MYSQL_DATABASE") ?: "waystones_test", System.getenv("WW_TEST_MYSQL_USER") ?: "root",
            System.getenv("WW_TEST_MYSQL_PASSWORD") ?: "", prefix, false, 2,
            System.getenv("WW_TEST_MYSQL_DRIVER") ?: "AUTO", "", false
        )
    }

    fun open(prefix: String = newPrefix()): Opened {
        val settings = settings(prefix)
        val folder = Files.createTempDirectory("ww-mysql").toFile()
        return Opened(MySqlStorage.open(settings, folder, quietLogger, false), prefix, folder)
    }
}

/** The whole repository contract against a real server: what the in-memory SQLite stand-in cannot prove. */
class RealMySqlRepositoriesTest : RepositoryContractTest() {
    private var opened: RealMySql.Opened? = null
    override fun createStorage(): Storage = RealMySql.open().also { opened = it }.storage
    override fun closeStorage() { opened?.close() }
}

class RealMySqlSchemaTest {
    private val sqliteTables = Tables.DEFAULT

    private fun names(t: Tables) = listOf(
        t.warps, t.discoveries, t.whitelist, t.warpGroups, t.warpCoOwners, t.notificationWarps, t.notificationModes,
        t.auditLog, t.deletedWarps, t.warpUsage, t.playerUsage, t.warpPlayerUsage
    )

    @Test
    fun everyTableAndColumnMatchesTheMigratedSqliteSchema() {
        RealMySql.open().use { mysql ->
            val sqlite = SqliteTestDb()
            try {
                val lite = sqlite.open().connection
                val real = mysql.storage.connection
                val pairs = names(sqliteTables).zip(names(real.tables))
                assertEquals(12, pairs.size)
                for ((liteTable, mysqlTable) in pairs) {
                    // islocked is the pre-access-level column of warps, kept in SQLite only (see MySqlSchemaParityTest)
                    val expected = lite.getResults("PRAGMA table_info($liteTable)").map { it.getString("name")!!.lowercase() }.toSet() -
                        (if (liteTable == sqliteTables.warps) setOf("islocked") else emptySet())
                    val actual = real.getResults(
                        "SELECT COLUMN_NAME AS name FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                        mysqlTable
                    ).map { it.getString("name")!!.lowercase() }.toSet()
                    assertTrue(expected.isNotEmpty(), "no SQLite columns for $liteTable")
                    assertEquals(expected, actual, "columns of $liteTable differ between SQLite and MySQL")
                }
            } finally {
                sqlite.close()
            }
        }
    }

    @Test
    fun everyTableUsesInnoDbAndUtf8mb4() {
        RealMySql.open().use { mysql ->
            val real = mysql.storage.connection
            for (table in names(real.tables)) {
                val row = real.getFirstRow(
                    "SELECT ENGINE AS engine, TABLE_COLLATION AS collation FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                    table
                )
                assertEquals("InnoDB", row?.getString("engine"), "$table engine")
                assertTrue(row?.getString("collation")?.startsWith("utf8mb4") == true, "$table collation is ${row?.getString("collation")}")
            }
        }
    }

    @Test
    fun openingTheSameDatabaseAgainChangesNothingAndKeepsTheVersion() {
        val prefix = RealMySql.newPrefix()
        val latest = MySqlMigrations.all().maxOf { it.toVersion }
        assertEquals(SQLiteMigrations.all().maxOf { it.toVersion }, latest, "MySQL and SQLite must reach the same version")
        val first = RealMySql.open(prefix)
        try {
            val table = first.storage.connection.tables.schemaVersion
            assertEquals(latest, first.storage.connection.getFirstRow("SELECT version FROM $table")?.getInt("version"))
            // A second start on the same tables is the upgrade path with nothing left to do
            val second = RealMySql.open(prefix)
            assertEquals(latest, second.storage.connection.getFirstRow("SELECT version FROM $table")?.getInt("version"))
            assertEquals(1, second.storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM $table")?.getInt("n"))
            second.storage.shutdown()
        } finally {
            first.close()
        }
    }
}
