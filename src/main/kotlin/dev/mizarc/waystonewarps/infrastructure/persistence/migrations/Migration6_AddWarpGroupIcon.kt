package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

class Migration6_AddWarpGroupIcon : Migration {
    override val fromVersion: Int = 5
    override val toVersion: Int = 6

    override fun migrate(db: Database) {
        db.addColumnIfMissing("warp_groups", "icon", "TEXT DEFAULT NULL")
        db.addColumnIfMissing("warp_groups", "iconMeta", "TEXT DEFAULT NULL")
    }
}
