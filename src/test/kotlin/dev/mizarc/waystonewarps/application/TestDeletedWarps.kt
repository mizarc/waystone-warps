package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import java.time.Instant
import java.util.UUID

/** The trash in memory. */
class TestDeletedWarps : DeletedWarpRepository {
    val entries = LinkedHashMap<UUID, DeletedWarp>()
    var failOnAdd: RuntimeException? = null

    override fun add(entry: DeletedWarp) {
        failOnAdd?.let { throw it }
        entries[entry.id] = entry
    }
    override fun getById(id: UUID) = entries[id]
    override fun getAll() = entries.values.sortedByDescending { it.deletedAt }
    override fun getByOwner(playerId: UUID) = getAll().filter { it.warp.playerId == playerId }
    override fun remove(id: UUID) { entries.remove(id) }
    override fun purgeOlderThan(cutoff: Instant): Int {
        val old = entries.values.filter { it.deletedAt.isBefore(cutoff) }.map { it.id }
        old.forEach { entries.remove(it) }
        return old.size
    }
}
