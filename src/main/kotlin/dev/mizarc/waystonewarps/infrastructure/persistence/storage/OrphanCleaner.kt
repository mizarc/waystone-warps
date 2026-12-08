package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import java.util.logging.Logger

/**
 * Removes rows that point at waystones or groups that no longer exist. Run after the schema is ready, so the tables
 * exist. Each statement stands alone, and nothing is removed when there are no waystones at all (an empty table is
 * more likely a problem than a real state, and is not worth deleting player data over).
 *
 * `player_usage` has no `warpId` and is left alone. The usage counters of a waystone in the trash are kept.
 */
internal object OrphanCleaner {
    fun run(db: SqlDatabase, logger: Logger) {
        try {
            val t = db.tables
            val warps = db.getFirstRow("SELECT COUNT(*) AS total FROM ${t.warps};")?.getInt("total") ?: 0
            if (warps == 0) return
            val cleaned = linkedMapOf<String, Int>()
            val steps = listOf(
                "discoveries" to "DELETE FROM ${t.discoveries} WHERE warpId NOT IN (SELECT id FROM ${t.warps});",
                "whitelist entries" to "DELETE FROM ${t.whitelist} WHERE warpId NOT IN (SELECT id FROM ${t.warps});",
                "co-owners" to "DELETE FROM ${t.warpCoOwners} WHERE warpId NOT IN (SELECT id FROM ${t.warps});",
                "notification settings" to "DELETE FROM ${t.notificationWarps} WHERE warpId NOT IN (SELECT id FROM ${t.warps});",
                // A trashed waystone keeps its counter so a restore does not lose it (deleted_warps.id is the original id)
                "usage counters" to "DELETE FROM ${t.warpUsage} WHERE warpId NOT IN (SELECT id FROM ${t.warps}) " +
                    "AND warpId NOT IN (SELECT id FROM ${t.deletedWarps});",
                "player usage counters per waystone" to "DELETE FROM ${t.warpPlayerUsage} WHERE warpId NOT IN (SELECT id FROM ${t.warps}) " +
                    "AND warpId NOT IN (SELECT id FROM ${t.deletedWarps});",
                "group links" to "UPDATE ${t.warps} SET groupId = NULL WHERE groupId IS NOT NULL AND groupId NOT IN (SELECT id FROM ${t.warpGroups});"
            )
            for ((label, sql) in steps) {
                val changed = runCatching { db.executeUpdate(sql) }
                    .onFailure { logger.warning("Orphan cleanup of $label failed: ${it.message}") }
                    .getOrDefault(0)
                if (changed > 0) cleaned[label] = changed
            }
            if (cleaned.isNotEmpty()) {
                logger.info("Removed leftover database rows: " + cleaned.entries.joinToString { "${it.value} ${it.key}" })
            }
        } catch (e: Exception) {
            logger.warning("Orphan cleanup was skipped: ${e.message}")
        }
    }
}
