package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/**
 * Usage statistics: how often each waystone was teleported to (`warp_usage`) and how often each player used a
 * waystone (`player_usage`). One row per waystone and one per player, so both stay small. `teleports` is a running
 * total and `lastUsed` is the epoch milliseconds of the last use. Nothing refers to the other tables (see
 * `OrphanCleaner` for when a `warp_usage` row is removed).
 */
class Migration12_CreateUsageStats : Migration {
    override val fromVersion: Int = 11
    override val toVersion: Int = 12

    override fun migrate(db: Database) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS warp_usage (" +
                "warpId TEXT NOT NULL, teleports INTEGER NOT NULL DEFAULT 0, lastUsed INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (warpId))"
        )
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS player_usage (" +
                "playerId TEXT NOT NULL, teleports INTEGER NOT NULL DEFAULT 0, lastUsed INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (playerId))"
        )
    }
}
