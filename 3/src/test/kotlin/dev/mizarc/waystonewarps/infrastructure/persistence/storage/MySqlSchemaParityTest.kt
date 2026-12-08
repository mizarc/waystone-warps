package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.trash.ArchivedCoOwner
import dev.mizarc.waystonewarps.domain.trash.ArchivedDiscovery
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.simpleWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.trash.DeletedWarpRepositorySQLite
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.infrastructure.persistence.JdbcTestStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.audit.AuditLogRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.coowner.CoOwnerRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.groups.WarpGroupRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import dev.mizarc.waystonewarps.infrastructure.persistence.notifications.DiscoveryNotificationRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.richWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.snapshot
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.whitelist.WhitelistRepositorySQLite
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * MySQL checks that need no MySQL server: the MySQL tables must match what the SQLite migrations produce (otherwise the
 * repositories or the SQLite import would break), and the SQLite import must copy everything.
 */
class MySqlSchemaParityTest {
    private val dbs = mutableListOf<SqliteTestDb>()
    private val targets = mutableListOf<JdbcTestStorage>()
    private fun newDb() = SqliteTestDb().also { dbs += it }
    private fun newTarget(prefix: String = "ww_") = JdbcTestStorage(prefix).also { targets += it }
    @AfterTest fun cleanUp() { dbs.forEach { it.close() }; targets.forEach { it.close() } }

    private class Layout(val notNull: Map<String, Boolean>, val primaryKey: Set<String>)

    private fun layoutOf(db: SqlDatabase, table: String): Layout {
        val info = db.getResults("PRAGMA table_info($table)")
        return Layout(
            notNull = info.associate { it.getString("name")!!.lowercase() to (it.getInt("notnull") == 1) },
            primaryKey = info.filter { (it.getInt("pk") ?: 0) > 0 }.map { it.getString("name")!!.lowercase() }.toSet()
        )
    }

    /**
     * Compares the SQLite tables (every SQLite migration run) with the MySQL tables as the test storage builds them: the
     * frozen baseline plus every MySQL migration, which is how a real MySQL database gets its tables too.
     */
    @Test
    fun mysqlTablesMatchTheMigratedSqliteTables() {
        val sqlite = newDb().open().connection
        val mysql = newTarget("").also {
            // schema_version is created by the migrator rather than the baseline
            it.connection.executeUpdate(JdbcTestStorage.toSqlite(MySqlSchema.schemaVersionStatement(it.connection.tables)))
        }.connection
        val tables = listOf(
            "schema_version", "warps", "discoveries", "whitelist", "warp_groups", "warp_coowners",
            "discovery_notification_warps", "discovery_notification_modes", "warp_audit_log", "deleted_warps",
            "warp_usage", "player_usage", "warp_player_usage"
        )
        for (table in tables) {
            val mine = layoutOf(mysql, table)
            val theirs = layoutOf(sqlite, table)
            assertTrue(theirs.notNull.isNotEmpty(), "$table does not exist in the SQLite schema")
            assertTrue(mine.notNull.isNotEmpty(), "$table does not exist in the MySQL schema")

            assertEquals(emptySet(), mine.notNull.keys - theirs.notNull.keys, "$table: MySQL columns SQLite lacks")
            // islocked is the pre-access-level column, kept in SQLite only
            assertEquals(emptySet(), theirs.notNull.keys - mine.notNull.keys - setOf("islocked"), "$table: SQLite columns MySQL lacks")
            // The SQLite warps table never had a primary key (MySQL gives it one on id); everywhere else the keys must agree
            if (theirs.primaryKey.isNotEmpty()) assertEquals(theirs.primaryKey, mine.primaryKey, "$table: primary key")
            else assertTrue(mine.primaryKey.isEmpty() || table == "warps", "$table: MySQL has a primary key that SQLite lacks")
            // Data copied from SQLite must never hit a NOT NULL that SQLite allowed (primary key columns excepted)
            val stricter = mine.notNull.filter { (column, notNull) -> notNull && theirs.notNull[column] != true && column !in mine.primaryKey }.keys
            assertEquals(emptySet(), stricter, "$table: NOT NULL in MySQL but nullable in SQLite")
        }
    }

    @Test
    fun theCoOwnerPermissionsColumnHasTheSameDefaultInBoth() {
        val sqlite = newDb().open().connection
        val mysql = newTarget("").connection
        for (db in listOf(sqlite, mysql)) {
            val column = db.getResults("PRAGMA table_info(warp_coowners)").single { it.getString("name") == "permissions" }
            assertEquals(1, column.getInt("notnull"))
            assertEquals("127", column.getString("dflt_value"))
        }
    }

    @Test
    fun theMySqlMigrationsCanRunAgainWithoutHarm() {
        val target = newTarget()
        target.connection.executeUpdate("INSERT INTO ww_warp_coowners (warpId, playerId) VALUES (?, ?)", "w", "p")
        for (migration in MySqlMigrations.all()) migration.migrate(target.connection) // the column exists already
        assertEquals(127, target.connection.getFirstRow("SELECT permissions FROM ww_warp_coowners")?.getInt("permissions"))
        assertEquals(1, target.connection.getResults("PRAGMA table_info(ww_warp_coowners)").count { it.getString("name") == "permissions" })
    }

    @Test
    fun baselineIsPrefixedAndCanRunTwice() {
        val prefixed = MySqlSchema.baselineStatements(Tables("pre_"))
        for (sql in prefixed) assertTrue(Regex("CREATE TABLE IF NOT EXISTS pre_\\w+ \\(").containsMatchIn(sql), sql)
        val target = newTarget() // creates the tables once; running the statements again must not fail
        for (sql in MySqlSchema.baselineStatements(target.connection.tables)) target.connection.executeUpdate(JdbcTestStorage.toSqlite(sql))
    }

    @Test
    fun importCopiesEveryTable() {
        val db = newDb()
        val source = db.open()
        val warp = richWarp()
        val player = UUID.randomUUID()
        val group = WarpGroup(warp.groupId!!, player, "Hub", "BOOKSHELF")
        WarpGroupRepositorySQLite(source).add(group)
        WarpRepositorySQLite(source).add(warp)
        val discovery = Discovery(warp.id, player, Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-02-01T00:00:00Z"), true)
        DiscoveryRepositorySQLite(source).add(discovery)
        WhitelistRepositorySQLite(source).add(Whitelist(warp.id, player))
        CoOwnerRepositorySQLite(source).grant(warp.id, player)
        val restricted = CoOwnerPermissions.of(CoOwnerPermission.RENAME, CoOwnerPermission.MOVE)
        CoOwnerRepositorySQLite(source).setPermissions(warp.id, player, restricted)
        DiscoveryNotificationRepositorySQLite(source).setEnabled(warp.id, player, true)
        DiscoveryNotificationRepositorySQLite(source).setMode(player, NotificationMode.CHAT)
        val logged = AuditEntry(UUID.randomUUID(), Instant.parse("2026-03-04T05:06:07.089Z"), AuditAction.TRANSFER, warp.id,
            "Hub \"1\"", "world: 1, 2, 3", player, null, "previous owner x")
        AuditLogRepositorySQLite(source).add(logged)
        val trashed = DeletedWarp(
            simpleWarp("In the trash"), Instant.parse("2026-05-06T07:08:09.123Z"), player, DeleteReason.INACTIVE,
            listOf(ArchivedCoOwner(player, restricted)), listOf(player),
            listOf(ArchivedDiscovery(player, Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-02-01T00:00:00Z"), true))
        )
        DeletedWarpRepositorySQLite(source).add(trashed)

        val target = newTarget()
        SqliteImporter(db.file, quietLogger).importAll(target.connection)

        assertEquals(warp.snapshot(), assertNotNull(WarpRepositorySQLite(target).getById(warp.id)).snapshot())
        val groupBack = assertNotNull(WarpGroupRepositorySQLite(target).getById(group.id))
        assertEquals(listOf("Hub", "BOOKSHELF", player), listOf(groupBack.name, groupBack.icon, groupBack.createdBy))
        val discoveryBack = assertNotNull(DiscoveryRepositorySQLite(target).getByWarpAndPlayer(warp.id, player))
        assertEquals(listOf(discovery.discoveredTime, discovery.lastVisitedTime, true),
            listOf(discoveryBack.discoveredTime, discoveryBack.lastVisitedTime, discoveryBack.isFavourite))
        assertTrue(WhitelistRepositorySQLite(target).isWhitelisted(warp.id, player))
        assertTrue(CoOwnerRepositorySQLite(target).isCoOwner(warp.id, player))
        assertEquals(restricted, CoOwnerRepositorySQLite(target).permissionsOf(warp.id, player), "what a co-owner may do is copied too")
        assertTrue(DiscoveryNotificationRepositorySQLite(target).isEnabledFor(warp.id, player))
        assertEquals(NotificationMode.CHAT, DiscoveryNotificationRepositorySQLite(target).getMode(player))
        assertEquals(listOf(logged), AuditLogRepositorySQLite(target).recent(10), "the audit log is copied too")
        val trashBack = assertNotNull(DeletedWarpRepositorySQLite(target).getById(trashed.id), "the trash is copied too")
        assertEquals(trashed.warp.snapshot(), trashBack.warp.snapshot())
        assertEquals(listOf(trashed.deletedAt, trashed.deletedBy, trashed.reason, trashed.coOwners, trashed.whitelist, trashed.discoveries),
            listOf(trashBack.deletedAt, trashBack.deletedBy, trashBack.reason, trashBack.coOwners, trashBack.whitelist, trashBack.discoveries))
    }

    @Test
    fun importOfAnOldFileFixesDuplicatesAndLockedWaystonesAndLeavesTheFileAlone() {
        val db = newDb()
        val source = db.open(SQLiteMigrations.all().take(1))
        val insert = "INSERT INTO warps (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, icon, block, isLocked) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
        val twice = UUID.randomUUID().toString(); val locked = UUID.randomUUID().toString()
        val owner = UUID.randomUUID().toString(); val world = UUID.randomUUID().toString()
        source.connection.executeUpdate(insert, twice, owner, "2024-01-01T00:00:00Z", "First", world, 1, 1, 1, "LODESTONE", "STONE", 0)
        source.connection.executeUpdate(insert, twice, owner, "2024-01-01T00:00:00Z", "Last", world, 1, 1, 1, "LODESTONE", "STONE", 0)
        source.connection.executeUpdate(insert, locked, owner, "2024-01-01T00:00:00Z", "Locked", world, 2, 2, 2, "LODESTONE", "STONE", 1)
        source.connection.executeUpdate("INSERT INTO whitelist (warpId, playerId, creationTime) VALUES (?, ?, ?)",
            locked, owner, "2024-01-01T00:00:00Z")

        val target = newTarget()
        SqliteImporter(db.file, quietLogger).importAll(target.connection)

        val warps = WarpRepositorySQLite(target)
        assertEquals(2, warps.getAll().size)
        assertEquals("Last", warps.getById(UUID.fromString(twice))?.name, "the last row for an id wins, as in the old in-memory map")
        assertEquals(WarpAccess.PRIVATE, warps.getById(UUID.fromString(locked))?.accessLevel)
        assertEquals(1, target.connection.getFirstRow("SELECT COUNT(*) AS n FROM ww_whitelist")?.getInt("n"))
        // tables the old file never had were skipped, and the file itself still holds all three rows
        assertEquals(3, source.connection.getFirstRow("SELECT COUNT(*) AS n FROM warps")?.getInt("n"))
    }

    @Test
    fun importOfAFileFromBeforeCoOwnerPermissionsGivesEveryCoOwnerEverything() {
        val db = newDb()
        // Migrations 0..4 end with the co-owner table but without its permissions column
        val source = db.open(SQLiteMigrations.all().take(5))
        val warpId = UUID.randomUUID(); val coOwner = UUID.randomUUID()
        source.connection.executeUpdate("INSERT INTO warp_coowners (warpId, playerId) VALUES (?, ?)", warpId.toString(), coOwner.toString())

        val target = newTarget()
        SqliteImporter(db.file, quietLogger).importAll(target.connection)

        val coOwners = CoOwnerRepositorySQLite(target)
        assertTrue(coOwners.isCoOwner(warpId, coOwner))
        assertEquals(CoOwnerPermissions.ALL, coOwners.permissionsOf(warpId, coOwner))
        assertEquals(127, target.connection.getFirstRow("SELECT permissions FROM ww_warp_coowners")?.getInt("permissions"))
    }
}
