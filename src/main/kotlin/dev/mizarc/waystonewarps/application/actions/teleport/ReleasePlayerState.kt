package dev.mizarc.waystonewarps.application.actions.teleport

import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.domain.playerstate.PlayerStateRepository
import java.util.UUID

/**
 * Drops a player's temporary state when they leave, so it does not pile up for everyone who ever joined. The state
 * holds the teleport cooldown, so it is kept while a cooldown is still running; otherwise logging out and back in
 * would skip the cooldown.
 */
class ReleasePlayerState(private val playerStateRepository: PlayerStateRepository,
                         private val playerAttributeService: PlayerAttributeService) {
    /**
     * Called when the player leaves. Removes their state, unless a cooldown is still running.
     * @return How many milliseconds the state still has to be kept for, or 0 if it was removed (or never existed).
     */
    fun onQuit(playerId: UUID, nowMillis: Long = System.currentTimeMillis()): Long {
        val state = playerStateRepository.getById(playerId) ?: return 0L
        state.isTeleporting = false
        val cooldownMillis = playerAttributeService.getTeleportCooldown(playerId) * 1000L
        val remaining = state.lastTeleportTime + cooldownMillis - nowMillis
        if (state.lastTeleportTime <= 0L || cooldownMillis <= 0L || remaining <= 0L) {
            playerStateRepository.remove(playerId)
            return 0L
        }
        return remaining
    }

    /** Removes the state outright, once the cooldown that kept it has run out. */
    fun remove(playerId: UUID) {
        playerStateRepository.remove(playerId)
    }
}
