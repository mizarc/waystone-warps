package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/**
 * The MySQL twin of SQLite `Migration9_AddCoOwnerPermissions`: a bit mask of what each co-owner may do, 127 (every
 * permission) for the co-owners that already exist. Written so that running it twice is harmless, because MySQL
 * cannot roll back a column that was added.
 */
internal class MySqlMigration9_AddCoOwnerPermissions : MySqlMigration {
    override val fromVersion: Int = 8
    override val toVersion: Int = 9

    override fun migrate(db: SqlDatabase) {
        val table = db.tables.warpCoOwners
        if (!db.columnExists(table, "permissions")) {
            db.executeUpdate("ALTER TABLE $table ADD COLUMN permissions INT NOT NULL DEFAULT 127")
        }
    }
}
