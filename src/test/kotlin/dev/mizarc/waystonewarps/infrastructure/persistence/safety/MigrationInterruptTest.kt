package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import co.aikar.idb.Database
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.Migration
import dev.mizarc.waystonewarps.infrastructure.persistence.migrations.SQLiteMigrations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A migration that dies part way never leaves a half-changed database, and the next start finishes the job. */
class MigrationInterruptTest {
    private val all = SQLiteMigrations.all()
    private val latest = all.maxOf { it.toVersion }

    private fun interruptedAfter(real: Migration) = object : Migration {
        override val fromVersion = real.fromVersion
        override val toVersion = real.toVersion
        override fun migrate(db: Database) {
            real.migrate(db)
            throw IllegalStateException("power cut")
        }
    }

    private fun failingBefore(real: Migration) = object : Migration {
        override val fromVersion = real.fromVersion
        override val toVersion = real.toVersion
        override fun migrate(db: Database) {
            throw IllegalStateException("power cut")
        }
    }

    @Test
    fun aDataMigrationInterruptedInsideItsTransactionChangesNothingAndTheRerunFinishes() {
        withDatabaseAt(1) { db, storage ->
            val sql = storage.connection
            val before = snapshot(sql)

            assertFailsWith<IllegalStateException> { db.migrate(storage, all.take(2) + interruptedAfter(all[2])) }

            assertEquals(1, SchemaSeed.version(sql), "the version moved although the migration did not finish")
            assertEquals(before, snapshot(sql), "the interrupted migration left changes behind")
            db.migrate(storage)
            assertEquals(latest, SchemaSeed.version(sql))
            val levels = sql.getResults("SELECT accessLevel FROM warps WHERE isLocked = 1").map { it.getString("accessLevel") }
            assertEquals(listOf("PRIVATE"), levels)
        }
    }

    @Test
    fun aFailureHalfwayThroughTheChainKeepsTheMigrationsThatFinishedAndTheRerunCompletes() {
        withDatabaseAt(8) { db, storage ->
            val sql = storage.connection

            assertFailsWith<IllegalStateException> { db.migrate(storage, all.take(11) + failingBefore(all[11])) }

            assertEquals(10, SchemaSeed.version(sql), "versions 9 and 10 were committed on their own")
            val tables = SchemaSeed.columnsOf(sql).keys
            assertTrue("warp_audit_log" in tables && "deleted_warps" !in tables, tables.toString())
            db.migrate(storage)
            assertEquals(latest, SchemaSeed.version(sql))
            assertEquals(3, sql.getFirstRow("SELECT COUNT(*) AS c FROM warps")?.getInt("c"))
            assertEquals(127, sql.getFirstRow("SELECT permissions AS p FROM warp_coowners")?.getInt("p"), "an old co-owner gets every permission")
        }
    }
}
