package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/** The MySQL twin of SQLite `Migration12_CreateUsageStats`. Safe to run twice. */
internal class MySqlMigration12_CreateUsageStats : MySqlMigration {
    override val fromVersion: Int = 11
    override val toVersion: Int = 12

    override fun migrate(db: SqlDatabase) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS ${db.tables.warpUsage} (" +
                "warpId CHAR(36) NOT NULL, teleports BIGINT NOT NULL DEFAULT 0, lastUsed BIGINT NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (warpId))${db.dialect.tableOptions}"
        )
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS ${db.tables.playerUsage} (" +
                "playerId CHAR(36) NOT NULL, teleports BIGINT NOT NULL DEFAULT 0, lastUsed BIGINT NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (playerId))${db.dialect.tableOptions}"
        )
    }
}
