package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.audit.AuditLogRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.time.Instant
import java.util.UUID

/** The record of who did what to which waystone. Actions take it as an optional parameter, so it is never required. */
interface AuditLog {
    /** Writes one entry. Never throws: a failure to log must not stop what is being logged. */
    fun record(action: AuditAction, warp: Warp, actor: UUID? = null, details: String = "")

    fun recent(count: Int): List<AuditEntry>
    fun byWarp(warpId: UUID, count: Int): List<AuditEntry>
    fun byPlayer(playerId: UUID, count: Int): List<AuditEntry>

    /** Entries of waystones whose id starts with [idPrefix] (also waystones that no longer exist), newest first. */
    fun byWarpPrefix(idPrefix: String, count: Int): List<AuditEntry>

    /** The entries in memory (the newest ones) that match [filter], newest first, at most [count]. */
    fun search(filter: AuditFilter, count: Int): List<AuditEntry> =
        if (count <= 0) emptyList() else recent(Int.MAX_VALUE).filter { filter.matches(it) }.take(count)

    /**
     * Entries that match [filter] and are older than the ones in memory, newest first, at most [count], read from the
     * database. BLOCKS: call it off the server threads only (see `AuditSearchRunner`). Empty when the memory holds the
     * whole log.
     */
    fun searchOlder(filter: AuditFilter, count: Int): List<AuditEntry> = emptyList()
}

/**
 * The audit log on top of a repository. [enabled] is read for every entry, so `audit_log_enabled` applies without a
 * restart. [worldName] turns a world id into the name written in the entry.
 */
class AuditLogService(
    private val repository: AuditLogRepository,
    private val enabled: () -> Boolean = { true },
    private val worldName: (UUID) -> String = { it.toString().take(8) },
    private val clock: () -> Instant = Instant::now,
    private val memoryLimit: Int = 5000
) : AuditLog {
    override fun record(action: AuditAction, warp: Warp, actor: UUID?, details: String) {
        try {
            if (!enabled()) return
            repository.add(
                AuditEntry(
                    id = UUID.randomUUID(),
                    time = clock(),
                    action = action,
                    warpId = warp.id,
                    warpName = WarpNames.plain(warp.name),
                    location = "${worldName(warp.worldId)}: ${warp.position.x}, ${warp.position.y}, ${warp.position.z}",
                    ownerId = warp.playerId,
                    actorId = actor,
                    details = details
                )
            )
        } catch (e: Exception) {
            // Logging is a side effect; the action it describes has already happened
        }
    }

    override fun recent(count: Int) = repository.recent(count)
    override fun byWarp(warpId: UUID, count: Int) = repository.byWarp(warpId, count)
    override fun byPlayer(playerId: UUID, count: Int) = repository.byPlayer(playerId, count)

    override fun searchOlder(filter: AuditFilter, count: Int): List<AuditEntry> = repository.searchOlder(filter, count)

    override fun byWarpPrefix(idPrefix: String, count: Int): List<AuditEntry> {
        val prefix = idPrefix.trim().lowercase()
        if (prefix.isEmpty()) return emptyList()
        return repository.recent(memoryLimit).filter { it.warpId.toString().startsWith(prefix) }.take(count)
    }
}
