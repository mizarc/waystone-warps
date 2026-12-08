package dev.mizarc.waystonewarps.infrastructure.persistence.discoveries

import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.sql.SQLException
import java.time.Instant
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Logger

class DiscoveryRepositorySQLite(private val storage: Storage): DiscoveryRepository {
    private val t = storage.connection.tables
    private val discoveries: ConcurrentHashMap<UUID, MutableSet<Discovery>> = ConcurrentHashMap()
    // Which players discovered each waystone, so asking who knows a waystone does not scan every player
    private val playersByWarp = ConcurrentHashMap<UUID, MutableSet<UUID>>()

    init {
        preload()
    }

    override fun getByWarp(warpId: UUID): Set<Discovery> {
        val discoverySet: MutableSet<Discovery> = mutableSetOf()
        for (playerId in playersByWarp[warpId] ?: return discoverySet) {
            discoveries[playerId]?.find { it.warpId == warpId }?.let { discoverySet.add(it) }
        }
        return discoverySet
    }

    override fun count(): Int = discoveries.values.sumOf { it.size }

    override fun getByPlayer(playerId: UUID): Set<Discovery> {
        return discoveries[playerId] ?: return emptySet()
    }

    override fun getByWarpAndPlayer(warpId: UUID, playerId: UUID): Discovery? {
        return discoveries[playerId]?.find { it.warpId == warpId }
    }

    override fun add(discovery: Discovery) {
        if (discoveries[discovery.playerId]?.any { it.warpId == discovery.warpId } == true) return
        try {
            storage.writer.write("add discovery ${discovery.warpId} for ${discovery.playerId}",
                "INSERT INTO ${t.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?,?,?,?,?)",
                listOf(discovery.warpId, discovery.playerId, discovery.discoveredTime,
                    discovery.lastVisitedTime, discovery.isFavourite)
            ) {
                discoveries.getOrPut(discovery.playerId) { ConcurrentHashMap.newKeySet<Discovery>() }.add(discovery)
                noteDiscoverer(discovery.warpId, discovery.playerId)
            }
        } catch (error: SQLException) {
            // Only reached when writes are synchronous. Not remembered in memory either, so the cache never
            // claims something the database lacks
            error.printStackTrace()
        }
    }

    override fun update(discovery: Discovery) {
        val playerDiscoveries = discoveries[discovery.playerId] ?: return
        storage.writer.write("update discovery ${discovery.warpId} for ${discovery.playerId}",
            "UPDATE ${t.discoveries} SET lastVisitedTime=?, isFavourite=? WHERE warpId=? AND playerId=?",
            listOf(discovery.lastVisitedTime, discovery.isFavourite, discovery.warpId, discovery.playerId)
        ) {
            // Find the existing discovery in the set
            val existingDiscovery = playerDiscoveries.find { it.warpId == discovery.warpId }
            if (existingDiscovery != null) {
                // Remove the old entry and add the updated one
                playerDiscoveries.remove(existingDiscovery)
            }
            playerDiscoveries.add(discovery)
        }
    }

    override fun remove(warpId: UUID, playerId: UUID) {
        try {
            storage.writer.write("remove discovery $warpId for $playerId",
                "DELETE FROM ${t.discoveries} WHERE warpId=? AND playerId=?", listOf(warpId, playerId)
            ) {
                discoveries[playerId]?.removeIf { it.warpId == warpId }
                forgetDiscoverer(warpId, playerId)
            }
        } catch (error: SQLException) {
            // Only reached when writes are synchronous
            error.printStackTrace()
        }
    }

    // compute() keeps adding and removing the last player of a waystone from losing each other's change
    private fun noteDiscoverer(warpId: UUID, playerId: UUID) {
        playersByWarp.compute(warpId) { _, players ->
            (players ?: ConcurrentHashMap.newKeySet<UUID>()).also { it.add(playerId) }
        }
    }

    private fun forgetDiscoverer(warpId: UUID, playerId: UUID) {
        playersByWarp.computeIfPresent(warpId) { _, players ->
            players.remove(playerId)
            if (players.isEmpty()) null else players
        }
    }

    /**
     * Fetches all warp discoveries from database and saves it to memory.
     */
    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM ${t.discoveries}")
        for (result in results) {
            // A row with a broken id or timestamp is skipped, so one bad row cannot stop the rest from loading
            try {
                val warpId = UUID.fromString(result.getString("warpId"))
                val playerId = UUID.fromString(result.getString("playerId"))
                val discoveredTime = Instant.parse(result.getString("discoveredTime"))
                val lastVisitedTime = Instant.parse(result.getString("lastVisitedTime"))
                // A missing flag means "not a favourite". Some drivers throw on a NULL number instead of returning null
                val isFavourite = (runCatching { result.getInt("isFavourite") }.getOrNull() ?: 0) != 0
                val discovery = Discovery(warpId, playerId, discoveredTime, lastVisitedTime, isFavourite)
                val foundDiscoveries = discoveries.getOrPut(playerId) { ConcurrentHashMap.newKeySet<Discovery>() }
                foundDiscoveries.add(discovery)
                noteDiscoverer(warpId, playerId)
            } catch (error: Exception) {
                Logger.getLogger("WaystoneWarps").warning(
                    "Skipped a discovery row that could not be read (warpId=${result.getString("warpId")}, " +
                        "playerId=${result.getString("playerId")}): ${error.message}")
            }
        }
    }
}
