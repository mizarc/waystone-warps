package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

class Migration5_CreateDiscoveryNotificationTables : Migration {
    override val fromVersion: Int = 4
    override val toVersion: Int = 5

    override fun migrate(db: Database) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS discovery_notification_warps (" +
                "warpId TEXT NOT NULL, " +
                "playerId TEXT NOT NULL, " +
                "PRIMARY KEY (warpId, playerId))"
        )
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS discovery_notification_modes (" +
                "playerId TEXT PRIMARY KEY, " +
                "mode TEXT NOT NULL)"
        )
    }
}
