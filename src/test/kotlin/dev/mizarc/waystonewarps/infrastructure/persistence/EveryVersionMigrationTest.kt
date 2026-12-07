package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A database left at ANY old schema version must come through the upgrade with every value it had. For each version
 * this fills every table with two rows (without knowing the columns), upgrades to the latest schema and checks that
 * every old column of every row is unchanged. A migration that rewrites, drops or truncates data fails here.
 */
class EveryVersionMigrationTest {
    @Test
    fun everyOldVersionKeepsEveryValueItHadWhenUpgraded() {
        val all = SQLiteMigrations.all()
        val latest = all.maxOf { it.toVersion }
        for (count in 1 until all.size) {
            val atVersion = count - 1
            val db = SqliteTestDb()
            try {
                val storage = db.open(all.take(count))
                val sql = storage.connection
                val seeded = GenericRows.tables(sql).filter { it != "schema_version" }
                assertTrue(seeded.isNotEmpty(), "version $atVersion has no tables")
                for (table in seeded) {
                    GenericRows.insertRow(sql, table, row = 0)
                    GenericRows.insertRow(sql, table, row = 1)
                }
                val columns = seeded.associateWith { table -> GenericRows.columns(sql, table).map { it.name } }
                val before = seeded.associateWith { GenericRows.dump(sql, it, columns.getValue(it)) }

                db.migrate(storage)

                assertEquals(latest, sql.getFirstRow("SELECT version FROM schema_version")?.getInt("version"), "version $atVersion")
                for (table in seeded) {
                    assertEquals(before.getValue(table), GenericRows.dump(sql, table, columns.getValue(table)),
                        "table $table changed its old data when upgraded from version $atVersion")
                }
            } finally {
                db.close()
            }
        }
    }
}
