package dev.mizarc.waystonewarps.domain.audit

import java.time.Instant
import java.util.UUID

/** Where audit entries are kept. Reads come from memory (the newest entries); writes go to the database. */
interface AuditLogRepository {
    fun add(entry: AuditEntry)

    /** The newest entries first, at most [limit]. */
    fun recent(limit: Int): List<AuditEntry>

    /** The newest entries about one waystone, newest first. */
    fun byWarp(warpId: UUID, limit: Int): List<AuditEntry>

    /** The newest entries where the player was the owner or the one who acted, newest first. */
    fun byPlayer(playerId: UUID, limit: Int): List<AuditEntry>

    /**
     * Deletes entries older than [olderThan] (when not null) and everything but the newest [keepNewest] entries (when
     * above 0). Meant to be run once at startup.
     */
    fun prune(olderThan: Instant?, keepNewest: Int)
}
