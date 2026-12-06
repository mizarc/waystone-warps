package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.*
import java.util.concurrent.ConcurrentHashMap

class WarpRepositorySQLite(private val storage: Storage): WarpRepository {
    private val t = storage.connection.tables
    // Concurrent because Folia calls the repositories from several region threads at once
    private val warps: MutableMap<UUID, Warp> = ConcurrentHashMap()
    // Block events ask for the waystone at a position constantly, so that lookup must not scan every waystone
    private val positions = WarpPositionIndex()
    // Menus, discovery and name checks ask for the waystones of one player, world, name or access level all the time,
    // so each of those lookups has its own index instead of a scan of every waystone
    private val byPlayer = KeyedIdIndex<UUID>()
    private val byWorld = KeyedIdIndex<UUID>()
    private val byName = KeyedIdIndex<NameKey>()
    private val byAccess = KeyedIdIndex<WarpAccess>()
    // getAll() is rebuilt only after something changed. Both the rebuild and the reset take the lock, and a change
    // resets it after the waystones are updated, so a stale copy is never kept
    private val snapshotLock = Any()
    @Volatile private var allSnapshot: Set<Warp>? = null

    private data class NameKey(val playerId: UUID, val name: String)

    private fun nameKey(playerId: UUID, name: String) =
        NameKey(playerId, name.uppercase(Locale.ROOT).lowercase(Locale.ROOT))

    private val iconMetaJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    init {
        preload()
    }

    override fun getAll(): Set<Warp> {
        allSnapshot?.let { return it }
        synchronized(snapshotLock) {
            allSnapshot?.let { return it }
            val snapshot = Collections.unmodifiableSet(warps.values.toSet())
            allSnapshot = snapshot
            return snapshot
        }
    }

    override fun getById(id: UUID): Warp? {
        return warps[id]
    }

    // A hit is checked against the waystone itself, so a waystone that was changed in place and not saved yet is
    // never listed under something it no longer has
    override fun getByPlayer(playerId: UUID): List<Warp> {
        return byPlayer.idsOf(playerId).mapNotNull { warps[it] }.filter { it.playerId == playerId }
    }

    override fun getByWorld(worldId: UUID): List<Warp> {
        return byWorld.idsOf(worldId).mapNotNull { warps[it] }.filter { it.worldId == worldId }
    }

    override fun getByAccessLevel(accessLevel: WarpAccess): List<Warp> {
        return byAccess.idsOf(accessLevel).mapNotNull { warps[it] }.filter { it.accessLevel == accessLevel }
    }

    override fun getByName(playerId: UUID, name: String): Warp? {
        for (id in byName.idsOf(nameKey(playerId, name))) {
            val warp = warps[id] ?: continue
            if (warp.playerId == playerId && warp.name.equals(name, ignoreCase = true)) return warp
        }
        return null
    }

    override fun getByPosition(position: Position3D, worldId: UUID): Warp? {
        val id = positions.idAt(worldId, position) ?: return null
        return warps[id]
    }

    override fun add(warp: Warp) {
        val iconMetaJsonString = iconMetaJson.encodeToString(warp.iconMeta)
        // Sync writes save first, so a failed save never leaves a waystone in memory that the database lacks.
        // Async writes update memory first and save on the writer thread, see DatabaseWriter
        storage.writer.write("add waystone ${warp.id}",
            "INSERT INTO ${t.warps} (id, playerId, creationTime, name, worldId, " +
                "positionX, positionY, positionZ, icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);",
            listOf(warp.id, warp.playerId, warp.creationTime, warp.name, warp.worldId,
                warp.position.x, warp.position.y, warp.position.z, warp.icon, iconMetaJsonString, warp.block,
                warp.accessLevel.name, warp.groupId, warp.paidCost, warp.skinPaidCost)
        ) { cache(warp) }
    }

    override fun update(warp: Warp) {
        val iconMetaJsonString = iconMetaJson.encodeToString(warp.iconMeta)
        storage.writer.write("update waystone ${warp.id}",
            "UPDATE ${t.warps} SET playerId=?, creationTime=?, name=?, worldId=?, " +
                "positionX=?, positionY=?, positionZ=?, icon=?, iconMeta=?, block=?, accessLevel=?, groupId=?, paidCost=?, skinPaidCost=? WHERE id=?",
            listOf(warp.playerId, warp.creationTime, warp.name, warp.worldId, warp.position.x, warp.position.y,
                warp.position.z, warp.icon, iconMetaJsonString, warp.block, warp.accessLevel.name, warp.groupId,
                warp.paidCost, warp.skinPaidCost, warp.id)
        ) { cache(warp) }
    }

    override fun remove(id: UUID) {
        storage.writer.write("remove waystone $id", "DELETE FROM ${t.warps} WHERE id=?", listOf(id)) {
            warps.remove(id)
            positions.remove(id)
            byPlayer.remove(id)
            byWorld.remove(id)
            byName.remove(id)
            byAccess.remove(id)
            forgetSnapshot()
        }
    }

    private fun forgetSnapshot() {
        synchronized(snapshotLock) { allSnapshot = null }
    }

    private fun cache(warp: Warp) {
        warps[warp.id] = warp
        positions.put(warp.id, warp.worldId, warp.position)
        byPlayer.put(warp.id, warp.playerId)
        byWorld.put(warp.id, warp.worldId)
        byName.put(warp.id, nameKey(warp.playerId, warp.name))
        byAccess.put(warp.id, warp.accessLevel)
        forgetSnapshot()
    }

    private fun preload() {
        val results = storage.connection.getResults("SELECT * FROM ${t.warps};")

        for (result in results) {
            val iconMeta = runCatching {
                val raw = result.getString("iconMeta")
                if (raw.isNullOrBlank()) IconMeta() else iconMetaJson.decodeFromString<IconMeta>(raw)
            }.getOrElse { ex ->
                ex.printStackTrace()
                IconMeta()
            }

            cache(Warp(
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
            ))
        }
    }
}
