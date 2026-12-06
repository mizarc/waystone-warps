package dev.mizarc.waystonewarps.infrastructure.persistence.migrations

import co.aikar.idb.Database

/**
 * The audit log: one row per change made to a waystone. `eventTime` is the epoch milliseconds as 13-digit text (see
 * `AuditLogRepositorySQLite`). The rows are deliberately not tied to the waystone, so the history of a deleted
 * waystone stays readable.
 */
class Migration10_CreateAuditLog : Migration {
    override val fromVersion: Int = 9
    override val toVersion: Int = 10

    override fun migrate(db: Database) {
        db.executeUpdate(
            "CREATE TABLE IF NOT EXISTS warp_audit_log (" +
                "id TEXT NOT NULL, eventTime TEXT NOT NULL, action TEXT NOT NULL, warpId TEXT NOT NULL, " +
                "warpName TEXT, location TEXT, ownerId TEXT, actorId TEXT, details TEXT, PRIMARY KEY (id))"
        )
        db.executeUpdate("CREATE INDEX IF NOT EXISTS idx_warp_audit_log_time ON warp_audit_log (eventTime)")
    }
}
