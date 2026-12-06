package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.teleport.ReleasePlayerState
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Frees a player's temporary state when they leave, keeping it only until a running teleport cooldown is over. */
class PlayerQuitListener(private val platform: PlatformScheduler): Listener, KoinComponent {
    private val releasePlayerState: ReleasePlayerState by inject()

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        val playerId = event.player.uniqueId
        val keepForMillis = releasePlayerState.onQuit(playerId)
        if (keepForMillis <= 0L) return
        // Removed once the cooldown has run out, unless the player is back by then (their next quit handles it)
        val ticks = keepForMillis / 50L + 20L
        platform.runGlobalLater(ticks) {
            if (Bukkit.getPlayer(playerId) == null) releasePlayerState.remove(playerId)
        }
    }
}
