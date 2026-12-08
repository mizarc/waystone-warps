package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/** The MySQL twin of SQLite `Migration13_CreateWarpPlayerUsage`. Safe to run twice. */
internal class MySqlMigration13_CreateWarpPlayerUsage : MySqlMigration {
    override val fromVersion: Int = 12
    override val toVersion: Int = 13

    override fun migrate(db: SqlDatabase) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS ${db.tables.warpPlayerUsage} (" +
                "playerId CHAR(36) NOT NULL, warpId CHAR(36) NOT NULL, teleports BIGINT NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (playerId, warpId))${db.dialect.tableOptions}"
        )
    }
}
