package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import IconMeta
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.richWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.simpleWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.snapshot
import dev.mizarc.waystonewarps.infrastructure.persistence.coowner.CoOwnerRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Old databases must come through an update with every waystone intact. Uses the real migrations on a real SQLite file. */
class SchemaMigratorTest {
    private val dbs = mutableListOf<SqliteTestDb>()
    private fun newDb() = SqliteTestDb().also { dbs += it }
    @AfterTest fun cleanUp() { dbs.forEach { it.close() } }

    private val latest = SQLiteMigrations.all().maxOf { it.toVersion }

    private fun version(storage: Storage): Int? = storage.connection.getFirstRow("SELECT version FROM schema_version")?.getInt("version")

    private fun schema(storage: Storage): Map<String, Set<String>> {
        val tables = storage.connection
            .getResults("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")
            .map { it.getString("name")!! }
        return tables.associateWith { table ->
            storage.connection.getResults("PRAGMA table_info($table)").map { it.getString("name")!!.lowercase() }.toSet()
        }
    }

    private val insertLegacyWarp = "INSERT INTO warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, block, isLocked) " +
        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"

    @Test
    fun migrationListIsOneUnbrokenChain() {
        val all = SQLiteMigrations.all()
        assertEquals((-1 until all.size - 1).toList(), all.map { it.fromVersion })
        all.forEach { assertEquals(it.fromVersion + 1, it.toVersion) }
    }

    @Test
    fun freshDatabaseEndsAtTheLatestVersion() {
        val storage = newDb().open()
        assertEquals(latest, version(storage))
    }

    @Test
    fun versionZeroDatabaseKeepsItsRowsWhenUpgraded() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(1))
        assertEquals(0, version(storage))
        val locked = UUID.randomUUID(); val open = UUID.randomUUID(); val unknown = UUID.randomUUID()
        val owner = UUID.randomUUID(); val world = UUID.randomUUID()
        storage.connection.executeUpdate(insertLegacyWarp, locked.toString(), owner.toString(), "2024-01-02T03:04:05Z", "Old one",
            world.toString(), 10, 64, -20, "LODESTONE", "STONE", 1)
        storage.connection.executeUpdate(insertLegacyWarp, open.toString(), owner.toString(), "2024-02-02T03:04:05Z", "Open one",
            world.toString(), 1, 2, 3, "LODESTONE", "STONE", 0)
        storage.connection.executeUpdate(insertLegacyWarp, unknown.toString(), owner.toString(), "2024-03-02T03:04:05Z", "No flag",
            world.toString(), 4, 5, 6, "LODESTONE", "STONE", null)
        storage.connection.executeUpdate("INSERT INTO discoveries (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)",
            locked.toString(), owner.toString(), "2024-01-03T00:00:00Z", "2024-01-04T00:00:00Z", 1)

        db.migrate(storage)

        assertEquals(latest, version(storage))
        val warps = WarpRepositorySQLite(storage)
        val old = assertNotNull(warps.getById(locked))
        assertEquals(listOf("Old one", Position3D(10, 64, -20), "LODESTONE", "STONE", Instant.parse("2024-01-02T03:04:05Z"), world, owner),
            listOf(old.name, old.position, old.icon, old.block, old.creationTime, old.worldId, old.playerId))
        assertEquals(WarpAccess.PRIVATE, old.accessLevel, "a locked waystone becomes private")
        assertEquals(WarpAccess.PUBLIC, warps.getById(open)?.accessLevel)
        assertEquals(WarpAccess.PUBLIC, warps.getById(unknown)?.accessLevel)
        assertEquals(listOf(null, null, null, IconMeta()), listOf(old.groupId, old.paidCost, old.skinPaidCost, old.iconMeta))

        val discovery: Discovery = assertNotNull(DiscoveryRepositorySQLite(storage).getByWarpAndPlayer(locked, owner))
        assertTrue(discovery.isFavourite)
        assertEquals(Instant.parse("2024-01-04T00:00:00Z"), discovery.lastVisitedTime)
    }

    @Test
    fun versionEightDatabaseGainsCoOwnerPermissionsAndEveryCoOwnerKeepsEverything() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(9))
        assertEquals(8, version(storage))
        val warpId = UUID.randomUUID(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        for (player in listOf(a, b)) {
            storage.connection.executeUpdate("INSERT INTO warp_coowners (warpId, playerId) VALUES (?, ?)", warpId.toString(), player.toString())
        }

        db.migrate(storage)

        assertEquals(latest, version(storage))
        val repo = CoOwnerRepositorySQLite(storage)
        assertEquals(setOf(a, b), repo.coOwnersOf(warpId).toSet(), "nobody lost their role")
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warpId, a))
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warpId, b))
        assertEquals(127, storage.connection.getFirstRow("SELECT permissions FROM warp_coowners WHERE playerId = ?", a.toString())?.getInt("permissions"))
    }

    @Test
    fun versionNineDatabaseGainsTheAuditLogAndKeepsItsWaystones() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(10))
        assertEquals(9, version(storage))
        storage.connection.executeUpdate("INSERT INTO warp_coowners (warpId, playerId) VALUES (?, ?)", "w", "p")

        db.migrate(storage)

        assertEquals(latest, version(storage))
        assertEquals(0, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM warp_audit_log")?.getInt("n"))
        assertEquals(1, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM warp_coowners")?.getInt("n"))
    }

    @Test
    fun versionTenDatabaseGainsTheTrashAndKeepsItsAuditLog() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(11))
        assertEquals(10, version(storage))
        storage.connection.executeUpdate(
            "INSERT INTO warp_audit_log (id, eventTime, action, warpId) VALUES (?, ?, ?, ?)", "a", "0000000000001", "CREATE", "w")

        db.migrate(storage)

        assertEquals(latest, version(storage))
        assertEquals(0, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM deleted_warps")?.getInt("n"))
        assertEquals(1, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM warp_audit_log")?.getInt("n"))
    }

    @Test
    fun versionElevenDatabaseGainsTheUsageTablesAndKeepsItsTrash() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(12))
        assertEquals(11, version(storage))
        storage.connection.executeUpdate(
            "INSERT INTO deleted_warps (id, playerId, creationTime, worldId, positionX, positionY, positionZ, deletedAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", "w", "p", "2026-01-01T00:00:00Z", "x", 1, 2, 3, "0000000000001")

        db.migrate(storage)

        assertEquals(latest, version(storage))
        assertEquals(0, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM warp_usage")?.getInt("n"))
        assertEquals(0, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM player_usage")?.getInt("n"))
        assertEquals(1, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM deleted_warps")?.getInt("n"))
    }

    @Test
    fun versionTwelveDatabaseGainsThePairTableAndKeepsItsUsageRows() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(13))
        assertEquals(12, version(storage))
        storage.connection.executeUpdate("INSERT INTO warp_usage (warpId, teleports, lastUsed) VALUES ('w', 4, 40)")

        db.migrate(storage)

        assertEquals(latest, version(storage))
        assertEquals(0, storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM warp_player_usage")?.getInt("n"))
        assertEquals(4, storage.connection.getFirstRow("SELECT teleports FROM warp_usage")?.getInt("teleports"))
    }

    @Test
    fun pairMigrationCanRunTwice() {
        val db = newDb()
        val storage = db.open()
        storage.connection.executeUpdate("INSERT INTO warp_player_usage (playerId, warpId, teleports) VALUES ('p', 'w', 5000000000)")
        storage.connection.executeUpdate("UPDATE schema_version SET version = 12")
        db.migrate(storage) // the table exists already and keeps its rows
        assertEquals(latest, version(storage))
        assertEquals(5_000_000_000L, storage.connection.getFirstRow("SELECT teleports FROM warp_player_usage")?.getLong("teleports"))
    }

    @Test
    fun usageMigrationCanRunTwice() {
        val db = newDb()
        val storage = db.open()
        storage.connection.executeUpdate("INSERT INTO warp_usage (warpId, teleports, lastUsed) VALUES ('w', 4, 40)")
        storage.connection.executeUpdate("UPDATE schema_version SET version = 11")
        db.migrate(storage) // the tables exist already and keep their rows
        assertEquals(latest, version(storage))
        assertEquals(4, storage.connection.getFirstRow("SELECT teleports FROM warp_usage")?.getInt("teleports"))
    }

    @Test
    fun trashMigrationCanRunTwice() {
        val db = newDb()
        val storage = db.open()
        storage.connection.executeUpdate("UPDATE schema_version SET version = 10")
        db.migrate(storage) // the table and its index exist already
        assertEquals(latest, version(storage))
    }

    @Test
    fun auditLogMigrationCanRunTwice() {
        val db = newDb()
        val storage = db.open()
        storage.connection.executeUpdate("UPDATE schema_version SET version = 9")
        db.migrate(storage) // the table and its index exist already
        assertEquals(latest, version(storage))
    }

    @Test
    fun coOwnerPermissionsMigrationCanRunTwice() {
        val db = newDb()
        val storage = db.open()
        // A start that stopped half way: the column exists, the version row still says 8
        storage.connection.executeUpdate("UPDATE schema_version SET version = 8")
        db.migrate(storage)
        assertEquals(latest, version(storage))
        assertEquals(1, storage.connection.getResults("PRAGMA table_info(warp_coowners)").count { it.getString("name") == "permissions" })
    }

    @Test
    fun versionSevenDatabaseGainsTheSkinColumnAndKeepsPaidCost() {
        val db = newDb()
        val storage = db.open(SQLiteMigrations.all().take(8))
        assertEquals(7, version(storage))
        val id = UUID.randomUUID()
        storage.connection.executeUpdate(
            "INSERT INTO warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, iconMeta, block, accessLevel, paidCost) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            id.toString(), UUID.randomUUID().toString(), "2025-05-05T05:05:05Z", "Paid", UUID.randomUUID().toString(),
            7, 8, 9, "LODESTONE", "{}", "STONE", "GLOBAL", "ITEM|DIAMOND||5.0|")

        db.migrate(storage)

        val warp = assertNotNull(WarpRepositorySQLite(storage).getById(id))
        assertEquals("ITEM|DIAMOND||5.0|", warp.paidCost)
        assertNull(warp.skinPaidCost)
        assertEquals(WarpAccess.GLOBAL, warp.accessLevel)
    }

    @Test
    fun upgradedSchemaEqualsAFreshSchema() {
        val fresh = newDb().open()
        val upgradedDb = newDb()
        val upgraded = upgradedDb.open(SQLiteMigrations.all().take(1))
        upgradedDb.migrate(upgraded)
        assertEquals(schema(fresh), schema(upgraded))
    }

    @Test
    fun migratingAgainChangesNothing() {
        val db = newDb()
        val storage = db.open()
        val warp = WarpRepositorySQLite(storage).also { it.add(richWarp()) }.getAll().single()
        db.migrate(storage)
        db.migrate(storage)
        assertEquals(latest, version(storage))
        assertEquals(warp.snapshot(), WarpRepositorySQLite(storage).getAll().single().snapshot())
    }

    @Test
    fun missingVersionTableIsWorkedOutFromTheColumns() {
        val db = newDb()
        val storage = db.open()
        val warp = WarpRepositorySQLite(storage).also { it.add(simpleWarp("keep")) }.getAll().single()
        storage.connection.executeUpdate("DROP TABLE schema_version")
        db.migrate(storage)
        assertEquals(latest, version(storage))
        assertEquals("keep", WarpRepositorySQLite(storage).getById(warp.id)?.name)
    }

    @Test
    fun everyOldSchemaWithoutAVersionTableIsRecognisedAndUpgraded() {
        // Databases from before schema_version existed: the version is worked out from which tables and columns are there
        val fresh = newDb().open()
        val all = SQLiteMigrations.all()
        for (from in 0 until all.size - 1) {
            val db = newDb()
            val storage = db.open(all.take(from + 1))
            assertEquals(from, version(storage))
            storage.connection.executeUpdate("DROP TABLE schema_version")

            db.migrate(storage)

            assertEquals(latest, version(storage), "upgrading from schema $from")
            assertEquals(schema(fresh), schema(storage), "upgrading from schema $from")
        }
    }

    @Test
    fun aMigrationThatFailsLeavesTheVersionAndTablesAsTheyWere() {
        val testDb = newDb()
        val storage = testDb.open()
        val broken = object : Migration {
            override val fromVersion = latest
            override val toVersion = latest + 1
            override fun migrate(db: Database) {
                db.executeUpdate("CREATE TABLE half_done (x INTEGER)")
                throw IllegalStateException("boom")
            }
        }

        assertFailsWith<IllegalStateException> { testDb.migrate(storage, SQLiteMigrations.all() + broken) }

        assertEquals(latest, version(storage))
        assertTrue("half_done" !in schema(storage).keys, "the failed migration's table was kept")
    }

    @Test
    fun databaseFromANewerPluginIsRefused() {
        val db = newDb()
        val storage = db.open()
        storage.connection.executeUpdate("UPDATE schema_version SET version=?", latest + 1)
        assertFailsWith<IllegalStateException> { db.migrate(storage) }
    }

}
