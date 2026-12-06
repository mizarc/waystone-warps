package dev.mizarc.waystonewarps.application.actions.teleport

import java.util.UUID

/**
 * Decides which pets travel with a player. The server side describes every nearby animal as a [Candidate] and this
 * returns the ones that follow, nearest first. Pure, so the rules can be tested without a server.
 */
object PetSelection {
    /**
     * @param isMount a horse, donkey or similar. They are never moved: dragging a mount away from its stable or
     * from somebody riding it is more likely to be a nuisance than a help.
     * @param isBusy it is carrying a passenger or is itself riding something.
     */
    data class Candidate(
        val id: UUID,
        val distance: Double,
        val isTamed: Boolean,
        val ownedByPlayer: Boolean,
        val isSitting: Boolean,
        val isMount: Boolean,
        val isBusy: Boolean
    )

    /** The ids of the pets to bring: tame, the player's own, standing, not a mount, within [radius], at most [max]. */
    fun select(candidates: List<Candidate>, radius: Double, max: Int): List<UUID> {
        if (max <= 0 || radius <= 0.0) return emptyList()
        return candidates
            .filter { it.isTamed && it.ownedByPlayer && !it.isSitting && !it.isMount && !it.isBusy && it.distance <= radius }
            .sortedBy { it.distance }
            .take(max)
            .map { it.id }
    }
}
