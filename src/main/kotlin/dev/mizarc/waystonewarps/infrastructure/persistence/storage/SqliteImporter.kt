package dev.mizarc.waystonewarps.infrastructure.persistence.storage

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import java.io.File
import java.sql.DriverManager
import java.util.logging.Logger

/**
 * Copies everything in `storage.sqlite` into a new MySQL database, once.
 *
 * The SQLite file is only read, never changed or deleted, and stays as a backup. It is read with plain SELECTs and
 * tolerates files from older plugin versions: a missing table is skipped and a missing column reads as empty.
 */
internal class SqliteImporter(
    private val sqliteFile: File,
    private val logger: Logger
) {
    fun importAll(target: SqlDatabase) {
        logger.info("Importing waystones from ${sqliteFile.name} into the new MySQL database.")
        DriverManager.getConnection("jdbc:sqlite:${sqliteFile.path}").use { connection ->
            val source = ConnectionDatabase(connection, Tables.DEFAULT, SqlDialect.SQLITE)
            val s = source.tables
            val t = target.tables

            copyWarps(source, target)
            copy(source, target, "groups", s.warpGroups,
                "INSERT INTO ${t.warpGroups} (id, name, createdBy, icon, iconMeta) VALUES (?, ?, ?, ?, ?)") { row ->
                listOf(row.getString("id"), row.getString("name"), row.getString("createdBy"),
                    row.getString("icon"), row.getString("iconMeta"))
            }
            copy(source, target, "discoveries", s.discoveries,
                "INSERT INTO ${t.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)") { row ->
                listOf(row.getString("warpId"), row.getString("playerId"), row.getString("discoveredTime"),
                    row.getString("lastVisitedTime"), row.getInt("isFavourite") ?: 0)
            }
            copy(source, target, "whitelist entries", s.whitelist,
                "INSERT INTO ${t.whitelist} (warpId, playerId, creationTime) VALUES (?, ?, ?)") { row ->
                listOf(row.getString("warpId"), row.getString("playerId"), row.getString("creationTime"))
            }
            copy(source, target, "co-owners", s.warpCoOwners,
                "INSERT INTO ${t.warpCoOwners} (warpId, playerId, permissions) VALUES (?, ?, ?)") { row ->
                // A file from before co-owner permissions has no such column: those co-owners may do everything
                listOf(row.getString("warpId"), row.getString("playerId"),
                    CoOwnerPermissions.fromStored(row.getInt("permissions")).mask)
            }
            copy(source, target, "notification settings", s.notificationWarps,
                "INSERT INTO ${t.notificationWarps} (warpId, playerId) VALUES (?, ?)") { row ->
                listOf(row.getString("warpId"), row.getString("playerId"))
            }
            copy(source, target, "notification modes", s.notificationModes,
                "INSERT INTO ${t.notificationModes} (playerId, mode) VALUES (?, ?)") { row ->
                listOf(row.getString("playerId"), row.getString("mode"))
            }
            copy(source, target, "audit log entries", s.auditLog,
                "INSERT INTO ${t.auditLog} (id, eventTime, action, warpId, warpName, location, ownerId, actorId, details) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)") { row ->
                listOf(row.getString("id"), row.getString("eventTime"), row.getString("action"), row.getString("warpId"),
                    row.getString("warpName"), row.getString("location"), row.getString("ownerId"),
                    row.getString("actorId"), row.getString("details"))
            }
            copy(source, target, "deleted waystones", s.deletedWarps,
                "INSERT INTO ${t.deletedWarps} (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, " +
                    "icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost, deletedAt, deletedBy, reason, " +
                    "coOwners, whitelist, discoveries) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)") { row ->
                listOf(row.getString("id"), row.getString("playerId"), row.getString("creationTime"), row.getString("name"),
                    row.getString("worldId"), row.getInt("positionX"), row.getInt("positionY"), row.getInt("positionZ"),
                    row.getString("icon"), row.getString("iconMeta"), row.getString("block"), row.getString("accessLevel"),
                    row.getString("groupId"), row.getString("paidCost"), row.getString("skinPaidCost"),
                    row.getString("deletedAt"), row.getString("deletedBy"), row.getString("reason"),
                    row.getString("coOwners"), row.getString("whitelist"), row.getString("discoveries"))
            }
            copy(source, target, "waystone usage counters", s.warpUsage,
                "INSERT INTO ${t.warpUsage} (warpId, teleports, lastUsed) VALUES (?, ?, ?)") { row ->
                listOf(row.getString("warpId"), row.getLong("teleports") ?: 0L, row.getLong("lastUsed") ?: 0L)
            }
            copy(source, target, "player usage counters", s.playerUsage,
                "INSERT INTO ${t.playerUsage} (playerId, teleports, lastUsed) VALUES (?, ?, ?)") { row ->
                listOf(row.getString("playerId"), row.getLong("teleports") ?: 0L, row.getLong("lastUsed") ?: 0L)
            }
            copy(source, target, "player usage counters per waystone", s.warpPlayerUsage,
                "INSERT INTO ${t.warpPlayerUsage} (playerId, warpId, teleports) VALUES (?, ?, ?)") { row ->
                listOf(row.getString("playerId"), row.getString("warpId"), row.getLong("teleports") ?: 0L)
            }
        }
        logger.info("Import finished. ${sqliteFile.name} was not changed and is not used while the database type is MYSQL.")
    }

    /**
     * The SQLite table has no primary key, so a waystone id could appear twice in old data. The plugin always kept
     * the last row for an id, so that is the one copied.
     */
    private fun copyWarps(source: SqlDatabase, target: SqlDatabase) {
        if (!tableExists(source, source.tables.warps)) return
        val byId = LinkedHashMap<String, List<Any?>>()
        var rowsRead = 0
        for (row in source.getResults("SELECT * FROM ${source.tables.warps}")) {
            rowsRead++
            val id = row.getString("id") ?: continue
            // Before access levels existed, a locked waystone was private
            val accessLevel = row.getString("accessLevel") ?: if (row.getInt("isLocked") == 1) "PRIVATE" else "PUBLIC"
            byId.remove(id)
            byId[id] = listOf(id, row.getString("playerId"), row.getString("creationTime"), row.getString("name"),
                row.getString("worldId"), row.getInt("positionX"), row.getInt("positionY"), row.getInt("positionZ"),
                row.getString("icon"), row.getString("iconMeta"), row.getString("block"), accessLevel,
                row.getString("groupId"), row.getString("paidCost"), row.getString("skinPaidCost"))
        }
        if (rowsRead != byId.size) logger.warning("${rowsRead - byId.size} duplicate waystone row(s) in SQLite were skipped.")
        target.executeBatch(
            "INSERT INTO ${target.tables.warps} (id, playerId, creationTime, name, worldId, positionX, positionY, " +
                "positionZ, icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            byId.values.toList()
        )
        logger.info("Imported ${byId.size} waystones.")
    }

    private fun copy(
        source: SqlDatabase,
        target: SqlDatabase,
        label: String,
        sourceTable: String,
        insert: String,
        toParams: (SqlRow) -> List<Any?>
    ) {
        if (!tableExists(source, sourceTable)) return
        val rows = source.getResults("SELECT * FROM $sourceTable").map(toParams)
        target.executeBatch(insert, rows)
        if (rows.isNotEmpty()) logger.info("Imported ${rows.size} $label.")
    }

    private fun tableExists(source: SqlDatabase, table: String): Boolean =
        source.getFirstRow("SELECT name FROM sqlite_master WHERE type='table' AND name=?", table) != null
}
