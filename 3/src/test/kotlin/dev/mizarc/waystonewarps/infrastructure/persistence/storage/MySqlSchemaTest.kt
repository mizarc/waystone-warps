package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MySqlSchemaTest {
    private val quiet: Logger = Logger.getLogger("MySqlSchemaTest").also { it.useParentHandlers = false }

    private class FakeRow(private val value: Int) : SqlRow {
        override fun getString(column: String): String? = value.toString()
        override fun getInt(column: String): Int? = value
    }

    /** Records statements and keeps the version row, with transactions that undo the version on failure. */
    private class FakeDb(override val tables: Tables = Tables("p_"), var version: Int? = null) : TransactionalSqlDatabase {
        override val dialect = SqlDialect.MYSQL
        val log = mutableListOf<String>()

        override fun getResults(sql: String, vararg params: Any?): List<SqlRow> {
            log += "Q:$sql"
            val current = version
            return if (sql.startsWith("SELECT version FROM") && current != null) listOf(FakeRow(current)) else emptyList()
        }

        override fun executeUpdate(sql: String, vararg params: Any?): Int {
            log += "U:$sql"
            if (sql.startsWith("INSERT INTO ${tables.schemaVersion}") || sql.startsWith("UPDATE ${tables.schemaVersion}")) {
                version = params[0] as Int
            }
            return 1
        }

        override fun <T> inTransaction(block: (SqlDatabase) -> T): T {
            val snapshot = version
            log += "BEGIN"
            try {
                val result = block(this)
                log += "COMMIT"
                return result
            } catch (e: Throwable) {
                version = snapshot
                log += "ROLLBACK"
                throw e
            }
        }

        override fun <T> withLock(name: String, timeoutSeconds: Int, block: () -> T): T {
            log += "LOCK:$name"
            try {
                return block()
            } finally {
                log += "UNLOCK"
            }
        }
    }

    private class Step(override val fromVersion: Int, override val toVersion: Int, private val ran: MutableList<Int>) : MySqlMigration {
        override fun migrate(db: SqlDatabase) { ran += toVersion }
    }

    private fun migrator(db: FakeDb, steps: List<MySqlMigration> = emptyList()) = MySqlSchemaMigrator(db, steps, quiet)

    @Test
    fun `a new database gets every table once, under the prefix, and version 8`() {
        val db = FakeDb()
        migrator(db).migrateToLatest()
        val creates = db.log.filter { it.startsWith("U:CREATE TABLE IF NOT EXISTS") }
        assertEquals(8, creates.size)
        for (name in listOf("schema_version", "warps", "discoveries", "whitelist", "warp_groups",
            "warp_coowners", "discovery_notification_warps", "discovery_notification_modes")) {
            assertTrue(creates.any { it.startsWith("U:CREATE TABLE IF NOT EXISTS p_$name (") }, name)
        }
        assertEquals(8, db.version)
        assertEquals("LOCK:waystones_p_schema", db.log.first())
        assertEquals("UNLOCK", db.log.last())
    }

    @Test
    fun `the import runs inside the transaction that records the version`() {
        val db = FakeDb()
        migrator(db).migrateToLatest { tx -> tx.executeUpdate("IMPORT") }
        val begin = db.log.indexOf("BEGIN")
        val import = db.log.indexOf("U:IMPORT")
        val version = db.log.indexOfFirst { it.startsWith("U:INSERT INTO p_schema_version") }
        val commit = db.log.indexOf("COMMIT")
        assertTrue(begin in 0 until import && import < version && version < commit, db.log.toString())
        assertTrue(db.log.indexOfFirst { it.startsWith("U:CREATE TABLE IF NOT EXISTS p_warps") } < begin)
    }

    @Test
    fun `a failed import leaves the database new so the next start tries again`() {
        val db = FakeDb()
        assertFailsWith<IllegalStateException> {
            migrator(db).migrateToLatest { tx -> tx.executeUpdate("IMPORT"); throw IllegalStateException("bad row") }
        }
        assertNull(db.version)
        assertTrue(db.log.contains("ROLLBACK"))
        assertEquals("UNLOCK", db.log.last())
        // The second start sees no version row and imports again
        var imported = false
        migrator(db).migrateToLatest { imported = true }
        assertTrue(imported)
        assertEquals(8, db.version)
    }

    @Test
    fun `an existing database is not touched and nothing is imported`() {
        val db = FakeDb(version = 8)
        var imported = false
        migrator(db).migrateToLatest { imported = true }
        assertTrue(!imported)
        assertTrue(db.log.none { it.contains("CREATE TABLE IF NOT EXISTS p_warps") })
        assertEquals(8, db.version)
    }

    @Test
    fun `a schema newer than this plugin is refused`() {
        assertFailsWith<IllegalStateException> { migrator(FakeDb(version = 99)).migrateToLatest() }
    }

    @Test
    fun `a schema older than the baseline is refused`() {
        assertFailsWith<IllegalStateException> { migrator(FakeDb(version = 3)).migrateToLatest() }
    }

    @Test
    fun `later migrations run in order for existing and new databases`() {
        val ran = mutableListOf<Int>()
        val steps = listOf(Step(9, 10, ran), Step(8, 9, ran))
        val existing = FakeDb(version = 8)
        migrator(existing, steps).migrateToLatest()
        assertEquals(10, existing.version)
        assertEquals(listOf(9, 10), ran)

        ran.clear()
        val fresh = FakeDb()
        migrator(fresh, steps).migrateToLatest()
        assertEquals(10, fresh.version)
        assertEquals(listOf(9, 10), ran)
    }

    @Test
    fun `a new database is brought up to date before the import and records the latest version`() {
        val ran = mutableListOf<Int>()
        val db = FakeDb()
        migrator(db, listOf(Step(8, 9, ran))).migrateToLatest { tx -> tx.executeUpdate("IMPORT") }
        assertEquals(listOf(9), ran)
        assertEquals(9, db.version)
        // The migrations run on the still empty tables, so what the import writes already has the final columns
        val firstTable = db.log.indexOfFirst { it.startsWith("U:CREATE TABLE IF NOT EXISTS p_warps") }
        val begin = db.log.indexOf("BEGIN")
        val import = db.log.indexOf("U:IMPORT")
        assertTrue(firstTable in 0 until begin && begin < import, db.log.toString())
    }

    @Test
    fun `a migration that fails on a new database leaves it new`() {
        val failing = object : MySqlMigration {
            override val fromVersion = 8
            override val toVersion = 9
            override fun migrate(db: SqlDatabase) { throw IllegalStateException("no") }
        }
        val db = FakeDb()
        var imported = false
        assertFailsWith<IllegalStateException> { migrator(db, listOf(failing)).migrateToLatest { imported = true } }
        assertNull(db.version)
        assertTrue(!imported)
        assertEquals("UNLOCK", db.log.last())
    }

    @Test
    fun `a gap in the migration chain is refused`() {
        val steps = listOf<MySqlMigration>(Step(9, 10, mutableListOf()))
        assertFailsWith<IllegalStateException> { migrator(FakeDb(version = 8), steps).migrateToLatest() }
    }

    @Test
    fun `two migrations to the same version are refused`() {
        val steps = listOf<MySqlMigration>(Step(8, 9, mutableListOf()), Step(8, 9, mutableListOf()))
        assertFailsWith<IllegalStateException> { migrator(FakeDb(version = 8), steps).migrateToLatest() }
    }

    @Test
    fun `without a prefix the plain table names are used`() {
        val db = FakeDb(tables = Tables(""))
        migrator(db).migrateToLatest()
        assertTrue(db.log.any { it.startsWith("U:CREATE TABLE IF NOT EXISTS warps (") })
        assertEquals("LOCK:waystones_schema", db.log.first())
    }

    @Test
    fun `MySQL and SQLite reach the same schema version`() {
        // Fails when a SQLite migration is added without its MySQL twin (or the other way round)
        assertEquals(
            SQLiteMigrations.all().maxOf { it.toVersion },
            MySqlSchemaMigrator.latestVersion(MySqlMigrations.all())
        )
    }

    @Test
    fun `latest version is the baseline when there are no migrations`() {
        assertEquals(MySqlSchema.BASELINE_VERSION, MySqlSchemaMigrator.latestVersion(emptyList()))
        assertEquals(12, MySqlSchemaMigrator.latestVersion(listOf(Step(11, 12, mutableListOf()))))
    }
}
