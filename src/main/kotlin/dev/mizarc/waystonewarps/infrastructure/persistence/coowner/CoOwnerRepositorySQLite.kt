package dev.mizarc.waystonewarps.infrastructure.persistence.coowner

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

class CoOwnerRepositorySQLite(private val storage: Storage) : CoOwnerRepository {
    private val t = storage.connection.tables
    private val d = storage.connection.dialect
    // Every (warp, player) grant, mirrored in memory so reads never touch the database. It is kept both ways, by
    // waystone and by player, so neither question scans every grant. Copy-on-write sets keep insertion order and are
    // safe to read from any region thread; writes are rare
    private val playersByWarp = ConcurrentHashMap<UUID, CopyOnWriteArraySet<UUID>>()
    private val warpsByPlayer = ConcurrentHashMap<UUID, CopyOnWriteArraySet<UUID>>()

    init {
        val rows = storage.connection.getResults("SELECT warpId, playerId FROM ${t.warpCoOwners}")
        for (row in rows) {
            remember(UUID.fromString(row.getString("warpId")), UUID.fromString(row.getString("playerId")))
        }
    }

    private fun remember(warpId: UUID, playerId: UUID) {
        playersByWarp.compute(warpId) { _, players -> (players ?: CopyOnWriteArraySet<UUID>()).also { it.add(playerId) } }
        warpsByPlayer.compute(playerId) { _, warps -> (warps ?: CopyOnWriteArraySet<UUID>()).also { it.add(warpId) } }
    }

    private fun forget(warpId: UUID, playerId: UUID) {
        playersByWarp.computeIfPresent(warpId) { _, players ->
            players.remove(playerId)
            if (players.isEmpty()) null else players
        }
        warpsByPlayer.computeIfPresent(playerId) { _, warps ->
            warps.remove(warpId)
            if (warps.isEmpty()) null else warps
        }
    }

    override fun isCoOwner(warpId: UUID, playerId: UUID): Boolean = playersByWarp[warpId]?.contains(playerId) == true

    override fun coOwnersOf(warpId: UUID): List<UUID> = playersByWarp[warpId]?.toList() ?: emptyList()

    override fun warpsCoOwnedBy(playerId: UUID): List<UUID> = warpsByPlayer[playerId]?.toList() ?: emptyList()

    override fun grant(warpId: UUID, playerId: UUID) {
        if (isCoOwner(warpId, playerId)) return
        storage.writer.write("grant co-owner $playerId on $warpId",
            "${d.insertIgnore} INTO ${t.warpCoOwners} (warpId, playerId) VALUES (?, ?)",
            listOf(warpId.toString(), playerId.toString())
        ) { remember(warpId, playerId) }
    }

    override fun revoke(warpId: UUID, playerId: UUID) {
        if (!isCoOwner(warpId, playerId)) return
        storage.writer.write("revoke co-owner $playerId on $warpId",
            "DELETE FROM ${t.warpCoOwners} WHERE warpId = ? AND playerId = ?",
            listOf(warpId.toString(), playerId.toString())
        ) { forget(warpId, playerId) }
    }

    override fun revokeAll(warpId: UUID) {
        storage.writer.write("revoke all co-owners on $warpId",
            "DELETE FROM ${t.warpCoOwners} WHERE warpId = ?", listOf(warpId.toString())
        ) { playersByWarp[warpId]?.toList()?.forEach { forget(warpId, it) } }
    }
}
