package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.GenericRows
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlDatabase
import java.util.UUID

/** Realistic rows for every table that exists at the schema version of the database they are put into. */
internal object SchemaSeed {
    fun id(n: Int): String = UUID(0L, n.toLong()).toString()

    private fun warp(n: Int, player: Int, locked: Int, access: String, group: String?): Map<String, Any?> = mapOf(
        "id" to id(100 + n), "playerId" to id(player), "creationTime" to "2026-03-04T05:06:07.123456789Z",
        "name" to "Home's \"base\" $n \u00fc\u2713", "worldId" to id(7), "positionX" to -1234 * n, "positionY" to -64 + n,
        "positionZ" to 98765 * n, "icon" to "DIAMOND", "block" to "OAK_LOG", "isLocked" to locked,
        "iconMeta" to "{\"strings\":[\"line, two\"]}", "accessLevel" to access, "groupId" to group,
        "paidCost" to "ITEM|DIAMOND||5.0|", "skinPaidCost" to "XP|||3.0|60"
    )

    private fun visit(warp: Int, player: Int, favourite: Int): Map<String, Any?> = mapOf(
        "warpId" to id(warp), "playerId" to id(player), "discoveredTime" to "2026-01-01T00:00:00Z",
        "lastVisitedTime" to "2026-01-02T00:00:00Z", "isFavourite" to favourite
    )

    val rows: Map<String, List<Map<String, Any?>>> = linkedMapOf(
        "warp_groups" to listOf(mapOf("id" to id(50), "name" to "Hubs", "createdBy" to id(1), "icon" to "COMPASS", "iconMeta" to "{}")),
        "warps" to listOf(warp(1, 1, 0, "PUBLIC", id(50)), warp(2, 1, 1, "PRIVATE", null), warp(3, 2, 0, "GLOBAL", null)),
        "discoveries" to listOf(visit(101, 2, 1), visit(103, 1, 0)),
        "whitelist" to listOf(mapOf("warpId" to id(102), "playerId" to id(2), "creationTime" to "2026-01-01T00:00:00Z")),
        "warp_coowners" to listOf(mapOf("warpId" to id(101), "playerId" to id(2), "permissions" to 5)),
        "discovery_notification_warps" to listOf(mapOf("warpId" to id(101), "playerId" to id(2))),
        "discovery_notification_modes" to listOf(mapOf("playerId" to id(2), "mode" to "BOTH")),
        "warp_audit_log" to listOf(mapOf(
            "id" to id(900), "eventTime" to "2026-02-01T00:00:00Z", "action" to "CREATE", "warpId" to id(101), "warpName" to "Home",
            "location" to "world 1 2 3", "ownerId" to id(1), "actorId" to id(1), "details" to "{\"a\":1}"
        )),
        "deleted_warps" to listOf(mapOf(
            "id" to id(120), "playerId" to id(1), "creationTime" to "2026-01-01T00:00:00Z", "name" to "Gone", "worldId" to id(7),
            "positionX" to 1, "positionY" to 2, "positionZ" to 3, "icon" to "STONE", "iconMeta" to null, "block" to "STONE",
            "accessLevel" to "PUBLIC", "groupId" to null, "paidCost" to "XP|||1.0|", "skinPaidCost" to null,
            "deletedAt" to "2026-02-02T00:00:00Z", "deletedBy" to id(1), "reason" to "test", "coOwners" to "[]",
            "whitelist" to "[]", "discoveries" to "[]"
        )),
        // One small and one beyond-int value: SQLite hands small numbers back as Integer
        "warp_usage" to listOf(
            mapOf("warpId" to id(101), "teleports" to 7, "lastUsed" to 1_790_000_000_000L),
            mapOf("warpId" to id(102), "teleports" to 5_000_000_000L, "lastUsed" to 3L)
        ),
        "player_usage" to listOf(mapOf("playerId" to id(1), "teleports" to 9, "lastUsed" to 1_790_000_000_001L)),
        "warp_player_usage" to listOf(mapOf("playerId" to id(1), "warpId" to id(101), "teleports" to 4))
    )

    /** Puts [rows] into every table [db] has, leaving out the columns that table does not have yet. */
    fun seed(db: SqlDatabase) {
        val tables = GenericRows.tables(db).toSet()
        for ((table, list) in rows) {
            if (table !in tables) continue
            val columns = GenericRows.columns(db, table).map { it.name }.toSet()
            for (row in list) {
                val values = row.filterKeys { it in columns }
                db.executeUpdate(
                    "INSERT INTO $table (${values.keys.joinToString()}) VALUES (${values.keys.joinToString { "?" }})",
                    *values.values.toTypedArray()
                )
            }
        }
    }

    fun columnsOf(db: SqlDatabase): Map<String, List<String>> =
        GenericRows.tables(db).filter { it != "schema_version" }.associateWith { t -> GenericRows.columns(db, t).map { it.name } }

    fun dump(db: SqlDatabase, table: String, columns: List<String>): List<Map<String, String?>> = GenericRows.dump(db, table, columns)

    fun version(db: SqlDatabase): Int? = db.getFirstRow("SELECT version FROM schema_version")?.getInt("version")
}
