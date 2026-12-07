package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The schema has no foreign keys, so [dev.mizarc.waystonewarps.infrastructure.persistence.storage.OrphanCleaner] is the
 * only thing that removes rows left behind for a waystone that no longer exists. This finds every table that has a
 * `warpId` column (so a table added later is included automatically), plants a row for a missing waystone in each, and
 * checks the cleaner removes them all. The audit log and the trash keep history on purpose and are skipped.
 */
class OrphanCleanerCoverageTest {
    private fun check(storage: Storage) {
        val db = storage.connection
        val t = db.tables
        WarpRepositorySQLite(storage).add(simpleWarp("keeper"))
        val grouped = simpleWarp("grouped", groupId = UUID.randomUUID(), x = 5)
        WarpRepositorySQLite(storage).add(grouped)

        val keepsHistory = setOf(t.auditLog, t.deletedWarps)
        val missing = UUID.randomUUID().toString()
        val planted = mutableListOf<String>()
        for (table in GenericRows.tables(db)) {
            if (table in keepsHistory) continue
            if (GenericRows.columns(db, table).none { it.name == "warpId" }) continue
            GenericRows.insertRow(db, table, mapOf("warpId" to missing))
            planted += table
        }
        assertTrue(planted.size >= 4, "found only $planted, the scan is probably broken")

        storage.sanitizeOrphans()

        for (table in planted) {
            val left = db.getFirstRow("SELECT COUNT(*) AS n FROM $table WHERE warpId = ?", missing)?.getInt("n")
            assertEquals(0, left, "$table still has rows for a waystone that does not exist: add it to OrphanCleaner")
        }
        assertEquals(2, db.getFirstRow("SELECT COUNT(*) AS n FROM ${t.warps}")?.getInt("n"), "real waystones must stay")
        assertEquals(null, db.getFirstRow("SELECT groupId FROM ${t.warps} WHERE id = ?", grouped.id.toString())?.getString("groupId"),
            "a waystone pointing at a missing group must lose the link")
    }

    @Test
    fun theSqliteDatabaseCleansEveryTableThatPointsAtWaystones() {
        val db = SqliteTestDb()
        try { check(db.open()) } finally { db.close() }
    }

    @Test
    fun thePrefixedJdbcDatabaseCleansEveryTableThatPointsAtWaystones() {
        JdbcTestStorage("ww_").use { check(it) }
    }
}
