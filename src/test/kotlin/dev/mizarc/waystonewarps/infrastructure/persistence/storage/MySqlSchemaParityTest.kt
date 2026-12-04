package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.infrastructure.persistence.JdbcTestStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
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
    private fun newTarget() = JdbcTestStorage("ww_").also { targets += it }
    @AfterTest fun cleanUp() { dbs.forEach { it.close() }; targets.forEach { it.close() } }

    private class Ddl(val table: String, val notNull: Map<String, Boolean>, val primaryKey: Set<String>)

    private fun parse(sql: String): Ddl {
        val table = Regex("CREATE TABLE IF NOT EXISTS (\\w+) \\(").find(sql)!!.groupValues[1]
        val start = sql.indexOf('(')
        var depth = 0
        var end = -1
        for (i in start until sql.length) {
            if (sql[i] == '(') depth++
            if (sql[i] == ')') { depth--; if (depth == 0) { end = i; break } }
        }
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        depth = 0
        for (c in sql.substring(start + 1, end)) {
            when {
                c == '(' -> { depth++; current.append(c) }
                c == ')' -> { depth--; current.append(c) }
                c == ',' && depth == 0 -> { parts += current.toString().trim(); current.clear() }
                else -> current.append(c)
            }
        }
        parts += current.toString().trim()
        val columns = linkedMapOf<String, Boolean>()
        var primaryKey = emptySet<String>()
        for (part in parts) {
            if (part.startsWith("PRIMARY KEY")) {
                primaryKey = Regex("\\((.*)\\)").find(part)!!.groupValues[1].split(",").map { it.trim().lowercase() }.toSet()
            } else {
                columns[part.substringBefore(' ').lowercase()] = part.contains("NOT NULL", ignoreCase = true)
            }
        }
        return Ddl(table, columns, primaryKey)
    }

    @Test
    fun mysqlTablesMatchTheMigratedSqliteTables() {
        val storage = newDb().open()
        val t = Tables("")
        val statements = MySqlSchema.baselineStatements(t) + MySqlSchema.schemaVersionStatement(t)
        assertTrue(statements.size >= 8, "expected the 7 data tables and schema_version")
        for (ddl in statements.map { parse(it) }) {
            val info = storage.connection.getResults("PRAGMA table_info(${ddl.table})")
            assertTrue(info.isNotEmpty(), "${ddl.table} does not exist in the SQLite schema")
            val sqliteNotNull = info.associate { it.getString("name")!!.lowercase() to (it.getInt("notnull") == 1) }
            val sqlitePk = info.filter { (it.getInt("pk") ?: 0) > 0 }.map { it.getString("name")!!.lowercase() }.toSet()

            assertEquals(emptySet(), ddl.notNull.keys - sqliteNotNull.keys, "${ddl.table}: MySQL columns SQLite lacks")
            // islocked is the pre-access-level column, kept in SQLite only
            assertEquals(emptySet(), sqliteNotNull.keys - ddl.notNull.keys - setOf("islocked"), "${ddl.table}: SQLite columns MySQL lacks")
            // The SQLite warps table never had a primary key (MySQL gives it one on id); everywhere else the keys must agree
            if (sqlitePk.isNotEmpty()) assertEquals(sqlitePk, ddl.primaryKey, "${ddl.table}: primary key")
            else assertTrue(ddl.primaryKey.isEmpty() || ddl.table == "warps", "${ddl.table}: MySQL has a primary key that SQLite lacks")
            // Data copied from SQLite must never hit a NOT NULL that SQLite allowed (primary key columns excepted)
            val stricter = ddl.notNull.filter { (column, notNull) -> notNull && sqliteNotNull[column] != true && column !in ddl.primaryKey }.keys
            assertEquals(emptySet(), stricter, "${ddl.table}: NOT NULL in MySQL but nullable in SQLite")
        }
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
        DiscoveryNotificationRepositorySQLite(source).setEnabled(warp.id, player, true)
        DiscoveryNotificationRepositorySQLite(source).setMode(player, NotificationMode.CHAT)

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
        assertTrue(DiscoveryNotificationRepositorySQLite(target).isEnabledFor(warp.id, player))
        assertEquals(NotificationMode.CHAT, DiscoveryNotificationRepositorySQLite(target).getMode(player))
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
}
