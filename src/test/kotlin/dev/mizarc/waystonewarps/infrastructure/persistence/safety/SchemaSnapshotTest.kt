package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.MySqlSchemaMigrator
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The schema after `migrateToLatest` is compared with a committed file, so any schema change has to be deliberate. */
class SchemaSnapshotTest {
    /** Bump this together with a new `schema-N.txt` when a migration is added on purpose. */
    private val expectedVersion = 13

    private fun describe(db: SqlDatabase, version: Int): String {
        val lines = mutableListOf("version $version")
        val tables = db.getResults("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
        for (table in tables.map { it.getString("name") }) {
            for (c in db.getResults("PRAGMA table_info($table)")) {
                lines += "$table.${c.getString("name")} ${c.getString("type")} notnull=${c.getInt("notnull")} " +
                    "default=${c.getString("dflt_value") ?: "none"} pk=${c.getInt("pk")}"
            }
        }
        val indexes = db.getResults("SELECT name, tbl_name FROM sqlite_master WHERE type='index' AND name NOT LIKE 'sqlite_%' ORDER BY name")
        for (i in indexes) lines += "index ${i.getString("name")} on ${i.getString("tbl_name")}"
        return lines.joinToString("\n") + "\n"
    }

    @Test
    fun theSchemaAfterMigratingMatchesTheCommittedSnapshot() {
        val db = SqliteTestDb()
        try {
            val sql = db.open().connection
            val actual = describe(sql, SchemaSeed.version(sql)!!)
            val file = File("src/test/resources/db/schema-$expectedVersion.txt")
            assertTrue(file.isFile, "missing ${file.path}. Create it with this content:\n$actual")
            assertEquals(
                file.readText().replace("\r\n", "\n"), actual,
                "The database schema changed. If that is deliberate, replace ${file.path} with the text below (new file name " +
                    "schema-N.txt and expectedVersion = N when the version went up).\n$actual"
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun theLatestVersionIsThirteenOnBothDatabases() {
        assertEquals(expectedVersion, SQLiteMigrations.all().maxOf { it.toVersion }, "SQLite latest version")
        assertEquals(expectedVersion, MySqlSchemaMigrator.latestVersion(MySqlMigrations.all()), "MySQL latest version")
        val first = File("src/test/resources/db/schema-$expectedVersion.txt").readLines().firstOrNull()
        assertEquals("version $expectedVersion", first, "the snapshot file names another version")
    }
}
