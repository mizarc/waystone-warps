package dev.mizarc.waystonewarps.infrastructure.persistence.trash

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import dev.mizarc.waystonewarps.domain.trash.TrashCodec
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlRow
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The trash table. Like the other repositories it reads everything once at startup and keeps it in memory (entries
 * expire after `soft_delete_days`, so there are few); every write goes through the database writer.
 *
 * `deletedAt` is the epoch milliseconds written with leading zeros to 13 digits, so it compares correctly as text on
 * both SQLite and MySQL, the same way as the audit log's time.
 */
class DeletedWarpRepositorySQLite(private val storage: Storage) : DeletedWarpRepository {
    private val t = storage.connection.tables
    private val entries = ConcurrentHashMap<UUID, DeletedWarp>()

    private val iconMetaJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    init {
        for (row in storage.connection.getResults("SELECT * FROM ${t.deletedWarps}")) {
            val entry = runCatching { read(row) }.getOrNull() ?: continue
            entries[entry.id] = entry
        }
    }

    private fun read(row: SqlRow): DeletedWarp? {
        val iconMeta = runCatching {
            val raw = row.getString("iconMeta")
            if (raw.isNullOrBlank()) IconMeta() else iconMetaJson.decodeFromString<IconMeta>(raw)
        }.getOrElse { IconMeta() }
        val deletedAt = row.getString("deletedAt")?.toLongOrNull() ?: return null
        val warp = Warp(
            UUID.fromString(row.getString("id")),
            UUID.fromString(row.getString("playerId")),
            Instant.parse(row.getString("creationTime")),
            row.getString("name") ?: "",
            UUID.fromString(row.getString("worldId")),
            Position3D(row.getInt("positionX") ?: return null, row.getInt("positionY") ?: return null,
                row.getInt("positionZ") ?: return null),
            row.getString("icon") ?: "LODESTONE",
            iconMeta,
            row.getString("block") ?: "",
            runCatching { WarpAccess.valueOf(row.getString("accessLevel") ?: "PUBLIC") }.getOrDefault(WarpAccess.PUBLIC),
            row.getString("groupId")?.let { runCatching { UUID.fromString(it) }.getOrNull() },
            row.getString("paidCost"),
            row.getString("skinPaidCost")
        )
        return DeletedWarp(
            warp, Instant.ofEpochMilli(deletedAt),
            row.getString("deletedBy")?.let { runCatching { UUID.fromString(it) }.getOrNull() },
            DeleteReason.fromStored(row.getString("reason")),
            TrashCodec.decodeCoOwners(row.getString("coOwners")),
            TrashCodec.decodeWhitelist(row.getString("whitelist")),
            TrashCodec.decodeDiscoveries(row.getString("discoveries"))
        )
    }

    override fun add(entry: DeletedWarp) {
        val warp = entry.warp
        val iconMetaText = iconMetaJson.encodeToString(warp.iconMeta)
        val values = listOf(warp.id, warp.playerId, warp.creationTime, warp.name, warp.worldId, warp.position.x,
            warp.position.y, warp.position.z, warp.icon, iconMetaText, warp.block, warp.accessLevel.name, warp.groupId,
            warp.paidCost, warp.skinPaidCost, TrashCodec.stamp(entry.deletedAt), entry.deletedBy?.toString(),
            entry.reason.name, TrashCodec.encodeCoOwners(entry.coOwners), TrashCodec.encodeWhitelist(entry.whitelist),
            TrashCodec.encodeDiscoveries(entry.discoveries))
        // A waystone can be deleted, restored and deleted again, so an older entry with the same id is replaced.
        // REPLACE INTO is one statement in both SQLite and MySQL, so a crash cannot lose the entry between two writes
        storage.writer.write("add trash entry ${warp.id}",
            "REPLACE INTO ${t.deletedWarps} (id, playerId, creationTime, name, worldId, positionX, positionY, positionZ, " +
                "icon, iconMeta, block, accessLevel, groupId, paidCost, skinPaidCost, deletedAt, deletedBy, reason, " +
                "coOwners, whitelist, discoveries) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            values
        ) { entries[entry.id] = entry }
    }

    override fun getById(id: UUID): DeletedWarp? = entries[id]

    override fun getAll(): List<DeletedWarp> = entries.values.sortedByDescending { it.deletedAt }

    override fun count(): Int = entries.size

    override fun getByOwner(playerId: UUID): List<DeletedWarp> = getAll().filter { it.warp.playerId == playerId }

    override fun remove(id: UUID) {
        storage.writer.write("remove trash entry $id", "DELETE FROM ${t.deletedWarps} WHERE id=?", listOf(id)) {
            entries.remove(id)
        }
    }

    override fun purgeOlderThan(cutoff: Instant): Int {
        val old = entries.values.filter { it.deletedAt.isBefore(cutoff) }.map { it.id }
        if (old.isEmpty()) return 0
        storage.writer.write("purge old trash entries", "DELETE FROM ${t.deletedWarps} WHERE deletedAt < ?",
            listOf(TrashCodec.stamp(cutoff))
        ) { old.forEach { entries.remove(it) } }
        return old.size
    }
}
