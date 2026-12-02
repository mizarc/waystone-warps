package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

class Migration6_AddWarpGroupIcon : Migration {
    override val fromVersion: Int = 5
    override val toVersion: Int = 6

    override fun migrate(db: Database) {
        runCatching { db.executeUpdate("ALTER TABLE warp_groups ADD COLUMN icon TEXT DEFAULT NULL;") }
        runCatching { db.executeUpdate("ALTER TABLE warp_groups ADD COLUMN iconMeta TEXT DEFAULT NULL;") }
    }
}
