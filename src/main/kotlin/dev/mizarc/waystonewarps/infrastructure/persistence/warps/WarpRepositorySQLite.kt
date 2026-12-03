package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import IconMeta
import co.aikar.idb.Database
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class WarpRepositorySQLite(private val storage: Storage<Database>): WarpRepository {
    // Concurrent because Folia calls the repositories from several region threads at once
    private val warps: MutableMap<UUID, Warp> = ConcurrentHashMap()

    private val iconMetaJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    init {
        preload()
    }

    override fun getAll(): Set<Warp> {
        return warps.values.toSet()
    }

    override fun getById(id: UUID): Warp? {
        return warps.values.firstOrNull { it.id == id }
    }

    override fun getByPlayer(playerId: UUID): List<Warp> {
        return warps.values.filter { it.playerId == playerId }
    }

    override fun getByWorld(worldId: UUID): List<Warp> {
        return warps.values.filter { it.worldId == worldId }
    }

    override fun getByName(playerId: UUID, name: String): Warp? {
        return warps.values.find { it.playerId == playerId && it.name.equals(name, ignoreCase = true) }
    }

    override fun getByPosition(position: Position3D, worldId: UUID): Warp? {
        return warps.values.firstOrNull { it.position == position && it.worldId == worldId }
    }

    override fun add(warp: Warp) {
        val iconMetaJsonString = iconMetaJson.encodeToString(warp.iconMeta)
        // The database goes first: if it fails the error goes to the caller and the cache never holds a warp that was not saved
        storage.connection.executeInsert("INSERT INTO warps (id, playerId, creationTime, name, worldId, " +
                "positionX, positionY, positionZ, icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);",
            warp.id, warp.playerId, warp.creationTime, warp.name, warp.worldId,
            warp.position.x, warp.position.y, warp.position.z, warp.icon, iconMetaJsonString, warp.block, warp.accessLevel.name, warp.groupId,
            warp.paidCost, warp.skinPaidCost)
        warps[warp.id] = warp
    }

    override fun update(warp: Warp) {
        val iconMetaJsonString = iconMetaJson.encodeToString(warp.iconMeta)
        storage.connection.executeUpdate("UPDATE warps SET playerId=?, creationTime=?, name=?, worldId=?, " +
                "positionX=?, positionY=?, positionZ=?, icon=?, iconMeta=?, block=?, accessLevel=?, groupId=?, paidCost=?, skinPaidCost=? WHERE id=?",
            warp.playerId, warp.creationTime, warp.name, warp.worldId, warp.position.x, warp.position.y,
            warp.position.z, warp.icon, iconMetaJsonString, warp.block, warp.accessLevel.name, warp.groupId, warp.paidCost,
            warp.skinPaidCost, warp.id)
        warps[warp.id] = warp
    }

    override fun remove(id: UUID) {
        storage.connection.executeUpdate("DELETE FROM warps WHERE id=?", id)
        warps.remove(id)
    }

    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM warps;")

        for (result in results) {
            val iconMeta = runCatching {
                val raw = result.getString("iconMeta")
                if (raw.isNullOrBlank()) IconMeta() else iconMetaJson.decodeFromString<IconMeta>(raw)
            }.getOrElse { ex ->
                ex.printStackTrace()
                IconMeta()
            }

            warps[UUID.fromString(result.getString("id"))] = Warp(
                UUID.fromString(result.getString("id")),
                UUID.fromString(result.getString("playerId")),
                Instant.parse(result.getString("creationTime")),
                result.getString("name"),
                UUID.fromString(result.getString("worldId")),
                Position3D(
                    result.getInt("positionX"),
                    result.getInt("positionY"),
                    result.getInt("positionZ")),
                result.getString("icon"),
                iconMeta,
                result.getString("block"),
                runCatching { WarpAccess.valueOf(result.getString("accessLevel") ?: "PUBLIC") }.getOrDefault(WarpAccess.PUBLIC),
                result.getString("groupId")?.let { runCatching { UUID.fromString(it) }.getOrNull() },
                result.getString("paidCost"),
                result.getString("skinPaidCost")
            )
        }
    }
}
