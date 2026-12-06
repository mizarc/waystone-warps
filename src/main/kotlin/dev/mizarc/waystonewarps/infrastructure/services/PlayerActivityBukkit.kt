package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.PlayerActivity
import org.bukkit.Bukkit
import java.time.Instant
import java.util.UUID

/**
 * Last-seen times from the server's own play data (`OfflinePlayer.lastPlayed`, 0 when the server has never recorded
 * the player). Reading it may touch the player data file, so call it off the main thread.
 */
class PlayerActivityBukkit : PlayerActivity {
    override fun lastSeen(playerId: UUID): Instant? {
        if (Bukkit.getPlayer(playerId) != null) return Instant.now()
        val lastPlayed = Bukkit.getOfflinePlayer(playerId).lastPlayed
        return if (lastPlayed <= 0L) null else Instant.ofEpochMilli(lastPlayed)
    }
}
