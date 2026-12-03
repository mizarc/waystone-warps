package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/** Remembers what was paid for each waystone's current skin, so changing the skin can refund exactly that. Existing waystones stay null. */
class Migration8_AddWarpSkinPaidCost : Migration {
    override val fromVersion: Int = 7
    override val toVersion: Int = 8

    override fun migrate(db: Database) {
        db.addColumnIfMissing("warps", "skinPaidCost", "TEXT DEFAULT NULL")
    }
}
