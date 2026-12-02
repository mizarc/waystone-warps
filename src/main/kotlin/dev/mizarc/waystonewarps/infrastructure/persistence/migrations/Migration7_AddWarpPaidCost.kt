package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/** Remembers what each extra waystone cost, so removing it can give back exactly that. Existing waystones stay null. */
class Migration7_AddWarpPaidCost : Migration {
    override val fromVersion: Int = 6
    override val toVersion: Int = 7

    override fun migrate(db: Database) {
        db.addColumnIfMissing("warps", "paidCost", "TEXT DEFAULT NULL")
    }
}
