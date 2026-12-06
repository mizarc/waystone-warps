package dev.mizarc.waystonewarps.infrastructure.persistence.whitelist

import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class WhitelistRepositorySQLite(private val storage: Storage): WhitelistRepository {
    private val t = storage.connection.tables
    private val whitelistMap = ConcurrentHashMap<UUID, MutableSet<UUID>>()
    // The reverse of whitelistMap (player -> waystones), so asking where a player is whitelisted does not scan all
    private val warpsByPlayer = ConcurrentHashMap<UUID, MutableSet<UUID>>()

    init {
        preload()
    }

    override fun isWhitelisted(warpId: UUID, playerId: UUID): Boolean {
        return whitelistMap[warpId]?.contains(playerId) == true
    }


    override fun getByWarp(warpId: UUID): List<UUID> {
        return whitelistMap[warpId]?.toList() ?: emptyList()
    }

    override fun getByPlayer(playerId: UUID): List<UUID> {
        return warpsByPlayer[playerId]?.toList() ?: emptyList()
    }

    override fun add(whitelist: Whitelist) {
        storage.writer.write("whitelist ${whitelist.playerId} on ${whitelist.warpId}",
            "INSERT INTO ${t.whitelist} (warpId, playerId, creationTime) VALUES (?, ?, ?);",
            listOf(whitelist.warpId, whitelist.playerId, Instant.now())
        ) {
            whitelistMap.computeIfAbsent(whitelist.warpId) { ConcurrentHashMap.newKeySet<UUID>() }.add(whitelist.playerId)
            noteWarp(whitelist.playerId, whitelist.warpId)
        }
    }

    override fun remove(warpId: UUID, playerId: UUID) {
        storage.writer.write("remove whitelist $playerId on $warpId",
            "DELETE FROM ${t.whitelist} WHERE warpId=? AND playerId=?", listOf(warpId, playerId)
        ) {
            whitelistMap[warpId]?.remove(playerId)
            if (whitelistMap[warpId]?.isEmpty() == true) {
                whitelistMap.remove(warpId)
            }
            forgetWarp(playerId, warpId)
        }
    }

    override fun removeByWarp(warpId: UUID) {
        storage.writer.write("remove whitelist of $warpId", "DELETE FROM ${t.whitelist} WHERE warpId=?", listOf(warpId)) {
            whitelistMap.remove(warpId)?.forEach { forgetWarp(it, warpId) }
        }
    }

    // compute() keeps adding and removing the last waystone of a player from losing each other's change
    private fun noteWarp(playerId: UUID, warpId: UUID) {
        warpsByPlayer.compute(playerId) { _, warps ->
            (warps ?: ConcurrentHashMap.newKeySet<UUID>()).also { it.add(warpId) }
        }
    }

    private fun forgetWarp(playerId: UUID, warpId: UUID) {
        warpsByPlayer.computeIfPresent(playerId) { _, warps ->
            warps.remove(warpId)
            if (warps.isEmpty()) null else warps
        }
    }

    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM ${t.whitelist};")
        for (result in results) {
            val warpId = UUID.fromString(result.getString("warpId"))
            val playerId = UUID.fromString(result.getString("playerId"))
            whitelistMap.computeIfAbsent(warpId) { ConcurrentHashMap.newKeySet<UUID>() }.add(playerId)
            noteWarp(playerId, warpId)
        }
    }
}