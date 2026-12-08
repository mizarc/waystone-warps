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
     * Entries that match [filter] and are older than everything this repository holds in memory, newest first, at most
     * [limit]. They come from the database, so this BLOCKS: never call it on a server thread. Returns nothing when the
     * memory already holds the whole log. The default knows no older entries (a repository that keeps nothing outside
     * memory).
     */
    fun searchOlder(filter: AuditFilter, limit: Int): List<AuditEntry> = emptyList()

    /** How many entries are held in memory (the newest window), for the admin status view. */
    fun count(): Int = recent(Int.MAX_VALUE).size

    /**
     * Deletes entries older than [olderThan] (when not null) and everything but the newest [keepNewest] entries (when
     * above 0). Meant to be run once at startup.
     */
    fun prune(olderThan: Instant?, keepNewest: Int)
}
