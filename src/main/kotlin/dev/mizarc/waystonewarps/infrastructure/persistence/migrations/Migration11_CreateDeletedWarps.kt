package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/**
 * The trash for soft-deleted waystones: a copy of the `warps` row plus when, by whom and why it was deleted, and the
 * co-owners, whitelist and discoveries as text (see `TrashCodec`). `deletedAt` is the epoch milliseconds as 13-digit
 * text. Nothing refers to the other tables, so a restore can never be blocked by a missing row.
 */
class Migration11_CreateDeletedWarps : Migration {
    override val fromVersion: Int = 10
    override val toVersion: Int = 11

    override fun migrate(db: Database) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS deleted_warps (" +
                "id TEXT NOT NULL, playerId TEXT NOT NULL, creationTime TEXT NOT NULL, name TEXT, worldId TEXT NOT NULL, " +
                "positionX INTEGER NOT NULL, positionY INTEGER NOT NULL, positionZ INTEGER NOT NULL, icon TEXT, " +
                "iconMeta TEXT, block TEXT, accessLevel TEXT, groupId TEXT, paidCost TEXT, skinPaidCost TEXT, " +
                "deletedAt TEXT NOT NULL, deletedBy TEXT, reason TEXT, coOwners TEXT, whitelist TEXT, discoveries TEXT, " +
                "PRIMARY KEY (id))"
        )
        db.executeUpdate("CREATE INDEX IF NOT EXISTS idx_deleted_warps_time ON deleted_warps (deletedAt)")
    }
}
