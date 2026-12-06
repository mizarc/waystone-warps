package dev.mizarc.waystonewarps.infrastructure.persistence.storage

/**
 * The MySQL twin of SQLite `Migration10_CreateAuditLog`. Safe to run twice: the table is created only when missing and
 * the index only when the table has none on `eventTime`.
 */
internal class MySqlMigration10_CreateAuditLog : MySqlMigration {
    override val fromVersion: Int = 9
    override val toVersion: Int = 10

    override fun migrate(db: SqlDatabase) {
        val table = db.tables.auditLog
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS $table (" +
                "id CHAR(36) NOT NULL, eventTime VARCHAR(16) NOT NULL, action VARCHAR(32) NOT NULL, " +
                "warpId CHAR(36) NOT NULL, warpName TEXT NULL, location TEXT NULL, ownerId CHAR(36) NULL, " +
                "actorId CHAR(36) NULL, details TEXT NULL, PRIMARY KEY (id)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4"
        )
        db.createIndexIfMissing(table, "idx_${table}_time", "eventTime")
    }
}
