package dev.mizarc.waystonewarps.infrastructure.persistence.notifications

import co.aikar.idb.Database
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DiscoveryNotificationRepositorySQLite(
    private val storage: Storage<Database>
) : DiscoveryNotificationRepository {
    // Mirrors of both tables so reads never touch the database.
    private val enabledPairs: MutableSet<Pair<UUID, UUID>> = ConcurrentHashMap.newKeySet()
    private val modes = ConcurrentHashMap<UUID, NotificationMode>()

    init {
        for (row in storage.connection.getResults("SELECT warpId, playerId FROM discovery_notification_warps")) {
            enabledPairs.add(UUID.fromString(row.getString("warpId")) to UUID.fromString(row.getString("playerId")))
        }
        for (row in storage.connection.getResults("SELECT playerId, mode FROM discovery_notification_modes")) {
            val mode = runCatching { NotificationMode.valueOf(row.getString("mode")) }.getOrNull() ?: continue
            modes[UUID.fromString(row.getString("playerId"))] = mode
        }
    }

    override fun isEnabledFor(warpId: UUID, playerId: UUID): Boolean = enabledPairs.contains(warpId to playerId)

    override fun setEnabled(warpId: UUID, playerId: UUID, enabled: Boolean) {
        if (enabled) {
            if (enabledPairs.contains(warpId to playerId)) return
            storage.connection.executeUpdate(
                "INSERT OR IGNORE INTO discovery_notification_warps (warpId, playerId) VALUES (?, ?)",
                warpId.toString(), playerId.toString()
            )
            enabledPairs.add(warpId to playerId)
        } else {
            if (!enabledPairs.contains(warpId to playerId)) return
            storage.connection.executeUpdate(
                "DELETE FROM discovery_notification_warps WHERE warpId = ? AND playerId = ?",
                warpId.toString(), playerId.toString()
            )
            enabledPairs.remove(warpId to playerId)
        }
    }

    override fun clearWarp(warpId: UUID) {
        storage.connection.executeUpdate("DELETE FROM discovery_notification_warps WHERE warpId = ?", warpId.toString())
        enabledPairs.removeAll { (warp, _) -> warp == warpId }
    }

    override fun getMode(playerId: UUID): NotificationMode = modes[playerId] ?: NotificationMode.DEFAULT

    override fun setMode(playerId: UUID, mode: NotificationMode) {
        storage.connection.executeUpdate(
            "INSERT OR REPLACE INTO discovery_notification_modes (playerId, mode) VALUES (?, ?)",
            playerId.toString(), mode.name
        )
        modes[playerId] = mode
    }
}
