package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/**
 * Lets the owner choose what each co-owner may do. The column holds a bit mask (see `CoOwnerPermissions`). Every
 * existing co-owner gets 127, which is every permission, so nobody loses anything on update.
 *
 * 127 is written out on purpose: a migration must keep doing the same thing even if the permission list grows later.
 * `CoOwnerPermissionsTest` pins `CoOwnerPermissions.ALL` to 127, so the two cannot drift apart unnoticed.
 */
class Migration9_AddCoOwnerPermissions : Migration {
    override val fromVersion: Int = 8
    override val toVersion: Int = 9

    override fun migrate(db: Database) {
        db.addColumnIfMissing("warp_coowners", "permissions", "INTEGER NOT NULL DEFAULT 127")
    }
}
