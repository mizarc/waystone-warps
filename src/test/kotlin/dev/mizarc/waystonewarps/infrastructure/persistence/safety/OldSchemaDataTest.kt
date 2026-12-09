package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A database left at any old schema version keeps its realistic rows through the upgrade to the latest schema. */
class OldSchemaDataTest {
    private val all = SQLiteMigrations.all()
    private val latest = all.maxOf { it.toVersion }

    @Test
    fun everyOldVersionKeepsItsRealisticRowsAndGainsOnlyDefaultsAtTheLatestVersion() {
        for (version in 0 until latest) withDatabaseAt(version) { db, storage ->
            val sql = storage.connection
            val oldColumns = SchemaSeed.columnsOf(sql)
            val before = oldColumns.mapValues { (table, columns) -> SchemaSeed.dump(sql, table, columns) }
            assertEquals(3, before.getValue("warps").size, "version $version: nothing was seeded")

            db.migrate(storage)

            assertEquals(latest, SchemaSeed.version(sql), "version $version")
            val now = SchemaSeed.columnsOf(sql)
            for ((table, columns) in oldColumns) {
                assertEquals(before.getValue(table), SchemaSeed.dump(sql, table, columns), "version $version: $table lost or changed data")
                // accessLevel is derived from isLocked, see the next test
                for (column in (now.getValue(table) - columns.toSet()).filter { it != "accessLevel" }) {
                    val expected = if (column == "permissions") "127" else null
                    val values = SchemaSeed.dump(sql, table, listOf(column)).map { it[column] }.toSet()
                    assertEquals(setOf(expected), values, "version $version: default of $table.$column")
                }
            }
            for (table in now.keys - oldColumns.keys) {
                val count = sql.getFirstRow("SELECT COUNT(*) AS c FROM $table")?.getInt("c")
                assertEquals(0, count, "version $version: the new table $table starts with rows")
            }
        }
    }

    @Test
    fun lockedFlagsBecomeAccessLevelsWhenAVersionZeroDatabaseIsUpgraded() {
        withDatabaseAt(0) { db, storage ->
            db.migrate(storage)
            val levels = storage.connection.getResults("SELECT id, accessLevel FROM warps")
                .associate { it.getString("id") to it.getString("accessLevel") }
            val expected = mapOf(SchemaSeed.id(101) to "PUBLIC", SchemaSeed.id(102) to "PRIVATE", SchemaSeed.id(103) to "PUBLIC")
            assertEquals(expected, levels)
        }
    }

    @Test
    fun waystonesFromAnUpgradedVersionZeroDatabaseLoadThroughTheRepositories() {
        withDatabaseAt(0) { db, storage ->
            db.migrate(storage)
            val warps = WarpRepositorySQLite(storage)
            assertEquals(3, warps.getAll().size)
            val locked = warps.getById(UUID.fromString(SchemaSeed.id(102)))!!
            assertEquals(WarpAccess.PRIVATE, locked.accessLevel)
            assertEquals(Position3D(-2468, -62, 197530), locked.position)
            assertEquals("Home's \"base\" 2 \u00fc\u2713", locked.name)
            assertNull(locked.groupId)
            assertNull(locked.paidCost)
            assertEquals(2, DiscoveryRepositorySQLite(storage).count())
        }
    }

    @Test
    fun everyMigrationCanRunAgainWithoutChangingDataOrSchema() {
        for (migration in all) withDatabaseAt(maxOf(migration.fromVersion, 0)) { _, storage ->
            val sql = storage.connection
            migration.migrate(storage.idb)
            val first = snapshot(sql)
            migration.migrate(storage.idb)
            assertEquals(first, snapshot(sql), "migration ${migration.toVersion} changed something when it ran a second time")
        }
    }

    @Test
    fun aVersionZeroDatabaseWithManyWaystonesKeepsEveryRow() {
        val count = 500 * repeatFactor()
        withDatabaseAt(0, seed = false) { db, storage ->
            DriverManager.getConnection("jdbc:sqlite:${db.file.path}").use { connection ->
                connection.autoCommit = false
                val insert = "INSERT INTO warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, block, isLocked) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                connection.prepareStatement(insert).use { statement ->
                    for (i in 1..count) {
                        statement.setString(1, SchemaSeed.id(1000 + i))
                        statement.setString(2, SchemaSeed.id(1 + i % 20))
                        statement.setString(3, "2026-01-01T00:00:00Z")
                        statement.setString(4, "w$i")
                        statement.setString(5, SchemaSeed.id(7))
                        statement.setInt(6, i)
                        statement.setInt(7, 64)
                        statement.setInt(8, -i)
                        statement.setString(9, "LODESTONE")
                        statement.setString(10, "STONE")
                        statement.setInt(11, i % 2)
                        statement.addBatch()
                    }
                    statement.executeBatch()
                }
                connection.commit()
            }

            db.migrate(storage)

            fun countWhere(where: String) = storage.connection.getFirstRow("SELECT COUNT(*) AS c FROM warps $where")?.getInt("c")
            assertEquals(count, countWhere(""))
            assertEquals(count / 2, countWhere("WHERE accessLevel = 'PRIVATE'"))
            assertEquals(count / 2, countWhere("WHERE accessLevel = 'PUBLIC'"))
        }
    }
}
