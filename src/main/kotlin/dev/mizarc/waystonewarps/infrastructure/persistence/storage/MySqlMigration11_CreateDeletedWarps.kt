package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/** The MySQL twin of SQLite `Migration11_CreateDeletedWarps`. Safe to run twice. */
internal class MySqlMigration11_CreateDeletedWarps : MySqlMigration {
    override val fromVersion: Int = 10
    override val toVersion: Int = 11

    override fun migrate(db: SqlDatabase) {
        val table = db.tables.deletedWarps
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS $table (" +
                "id CHAR(36) NOT NULL, playerId CHAR(36) NOT NULL, creationTime VARCHAR(64) NOT NULL, name TEXT NULL, " +
                "worldId CHAR(36) NOT NULL, positionX INT NOT NULL, positionY INT NOT NULL, positionZ INT NOT NULL, " +
                "icon TEXT NULL, iconMeta MEDIUMTEXT NULL, block TEXT NULL, accessLevel VARCHAR(32) NULL, " +
                "groupId CHAR(36) NULL, paidCost TEXT NULL, skinPaidCost TEXT NULL, " +
                "deletedAt VARCHAR(16) NOT NULL, deletedBy CHAR(36) NULL, reason VARCHAR(32) NULL, " +
                "coOwners MEDIUMTEXT NULL, whitelist MEDIUMTEXT NULL, discoveries MEDIUMTEXT NULL, " +
                "PRIMARY KEY (id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
        )
        db.createIndexIfMissing(table, "idx_${table}_time", "deletedAt")
    }
}
