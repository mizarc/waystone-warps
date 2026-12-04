package dev.mizarc.waystonewarps.infrastructure.persistence.notifications

import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DiscoveryNotificationRepositorySQLite(
    private val storage: Storage
) : DiscoveryNotificationRepository {
    private val t = storage.connection.tables
    private val d = storage.connection.dialect
    // Mirrors of both tables so reads never touch the database.
    private val enabledPairs: MutableSet<Pair<UUID, UUID>> = ConcurrentHashMap.newKeySet()
    private val modes = ConcurrentHashMap<UUID, NotificationMode>()

    init {
        for (row in storage.connection.getResults("SELECT warpId, playerId FROM ${t.notificationWarps}")) {
            enabledPairs.add(UUID.fromString(row.getString("warpId")) to UUID.fromString(row.getString("playerId")))
        }
        for (row in storage.connection.getResults("SELECT playerId, mode FROM ${t.notificationModes}")) {
            val mode = runCatching { NotificationMode.valueOf(row.getString("mode")) }.getOrNull() ?: continue
            modes[UUID.fromString(row.getString("playerId"))] = mode
        }
    }

    override fun isEnabledFor(warpId: UUID, playerId: UUID): Boolean = enabledPairs.contains(warpId to playerId)

    override fun setEnabled(warpId: UUID, playerId: UUID, enabled: Boolean) {
        if (enabled) {
            if (enabledPairs.contains(warpId to playerId)) return
            storage.writer.write("enable notifications for $playerId on $warpId",
                "${d.insertIgnore} INTO ${t.notificationWarps} (warpId, playerId) VALUES (?, ?)",
                listOf(warpId.toString(), playerId.toString())
            ) { enabledPairs.add(warpId to playerId) }
        } else {
            if (!enabledPairs.contains(warpId to playerId)) return
            storage.writer.write("disable notifications for $playerId on $warpId",
                "DELETE FROM ${t.notificationWarps} WHERE warpId = ? AND playerId = ?",
                listOf(warpId.toString(), playerId.toString())
            ) { enabledPairs.remove(warpId to playerId) }
        }
    }

    override fun clearWarp(warpId: UUID) {
        storage.writer.write("clear notifications on $warpId",
            "DELETE FROM ${t.notificationWarps} WHERE warpId = ?", listOf(warpId.toString())
        ) { enabledPairs.removeAll { (warp, _) -> warp == warpId } }
    }

    override fun getMode(playerId: UUID): NotificationMode = modes[playerId] ?: NotificationMode.DEFAULT

    override fun setMode(playerId: UUID, mode: NotificationMode) {
        storage.writer.write("set notification mode of $playerId",
            "REPLACE INTO ${t.notificationModes} (playerId, mode) VALUES (?, ?)",
            listOf(playerId.toString(), mode.name)
        ) { modes[playerId] = mode }
    }
}
