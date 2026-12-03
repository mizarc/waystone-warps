package dev.mizarc.waystonewarps.infrastructure.persistence.coowner

import co.aikar.idb.Database
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

class CoOwnerRepositorySQLite(private val storage: Storage<Database>) : CoOwnerRepository {
    // Every (warp, player) grant, mirrored in memory so reads never touch the database.
    // Copy-on-write keeps insertion order and is safe to read from any region thread; writes are rare
    private val grants = CopyOnWriteArraySet<Pair<UUID, UUID>>()

    init {
        val rows = storage.connection.getResults("SELECT warpId, playerId FROM warp_coowners")
        for (row in rows) {
            grants.add(UUID.fromString(row.getString("warpId")) to UUID.fromString(row.getString("playerId")))
        }
    }

    override fun isCoOwner(warpId: UUID, playerId: UUID): Boolean = grants.contains(warpId to playerId)

    override fun coOwnersOf(warpId: UUID): List<UUID> {
        return grants.filter { (warp, _) -> warp == warpId }.map { (_, player) -> player }
    }

    override fun warpsCoOwnedBy(playerId: UUID): List<UUID> {
        return grants.filter { (_, player) -> player == playerId }.map { (warp, _) -> warp }
    }

    override fun grant(warpId: UUID, playerId: UUID) {
        if (grants.contains(warpId to playerId)) return
        storage.connection.executeUpdate(
            "INSERT OR IGNORE INTO warp_coowners (warpId, playerId) VALUES (?, ?)",
            warpId.toString(), playerId.toString()
        )
        grants.add(warpId to playerId)
    }

    override fun revoke(warpId: UUID, playerId: UUID) {
        if (!grants.contains(warpId to playerId)) return
        storage.connection.executeUpdate(
            "DELETE FROM warp_coowners WHERE warpId = ? AND playerId = ?",
            warpId.toString(), playerId.toString()
        )
        grants.remove(warpId to playerId)
    }

    override fun revokeAll(warpId: UUID) {
        storage.connection.executeUpdate("DELETE FROM warp_coowners WHERE warpId = ?", warpId.toString())
        grants.removeIf { it.first == warpId }
    }
}
