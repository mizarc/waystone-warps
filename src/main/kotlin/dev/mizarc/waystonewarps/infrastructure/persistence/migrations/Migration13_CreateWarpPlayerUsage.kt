package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/**
 * How often each player teleported to each waystone (`warp_player_usage`): one row per (player, waystone) pair that was
 * ever used, holding a running total. Measure only: nothing shows it yet. Like `warp_usage`, nothing refers to the other
 * tables (see `OrphanCleaner` for when a row is removed).
 */
class Migration13_CreateWarpPlayerUsage : Migration {
    override val fromVersion: Int = 12
    override val toVersion: Int = 13

    override fun migrate(db: Database) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS warp_player_usage (" +
                "playerId TEXT NOT NULL, warpId TEXT NOT NULL, teleports INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (playerId, warpId))"
        )
    }
}
