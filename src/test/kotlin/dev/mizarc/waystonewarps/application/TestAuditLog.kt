package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.audit.AuditLogRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import java.time.Instant
import java.util.UUID

/** An [AuditLog] that only remembers what it was asked to record. */
class TestAuditLog : AuditLog {
    data class Recorded(val action: AuditAction, val warpId: UUID, val ownerId: UUID, val actor: UUID?, val details: String)

    val records = mutableListOf<Recorded>()
    override fun record(action: AuditAction, warp: Warp, actor: UUID?, details: String) {
        records += Recorded(action, warp.id, warp.playerId, actor, details)
    }
    override fun recent(count: Int) = emptyList<AuditEntry>()
    override fun byWarp(warpId: UUID, count: Int) = emptyList<AuditEntry>()
    override fun byPlayer(playerId: UUID, count: Int) = emptyList<AuditEntry>()
    override fun byWarpPrefix(idPrefix: String, count: Int) = emptyList<AuditEntry>()
}

/** A repository in memory, oldest entry first in [entries]. */
class TestAuditRepository : AuditLogRepository {
    val entries = mutableListOf<AuditEntry>()
    var failOnAdd: RuntimeException? = null
    /** What [searchOlder] knows beyond the memory, newest first. */
    var older: List<AuditEntry> = emptyList()
    override fun add(entry: AuditEntry) {
        failOnAdd?.let { throw it }
        entries += entry
    }
    override fun recent(limit: Int) = entries.asReversed().take(limit)
    override fun byWarp(warpId: UUID, limit: Int) = entries.asReversed().filter { it.warpId == warpId }.take(limit)
    override fun byPlayer(playerId: UUID, limit: Int) =
        entries.asReversed().filter { it.ownerId == playerId || it.actorId == playerId }.take(limit)
    override fun searchOlder(filter: AuditFilter, limit: Int) = older.filter { filter.matches(it) }.take(limit)
    override fun prune(olderThan: Instant?, keepNewest: Int) {
        if (olderThan != null) entries.removeAll { it.time.isBefore(olderThan) }
        if (keepNewest > 0 && entries.size > keepNewest) entries.subList(0, entries.size - keepNewest).clear()
    }
}
