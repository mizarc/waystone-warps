package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.positioning.distanceInBlocks
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/** Looks waystones up for the admin commands: by owner, by what is near a point, and by the start of an id. */
class FindWarps(private val warpRepository: WarpRepository) {

    /** What typing the start of an id found. */
    sealed class IdMatch {
        data class Found(val warp: Warp) : IdMatch()
        data object None : IdMatch()
        data class Ambiguous(val count: Int) : IdMatch()
    }

    /** Every waystone [ownerId] owns, A-Z. */
    fun byOwner(ownerId: UUID): List<Warp> =
        warpRepository.getByPlayer(ownerId).sortedBy { WarpNames.plain(it.name).lowercase() }

    /** Waystones within [radius] blocks of [point] in its world, closest first, with their distance. */
    fun near(point: WorldPoint, radius: Double): List<Pair<Warp, Double>> =
        warpRepository.getByWorld(point.worldId)
            .mapNotNull { warp -> distanceInBlocks(warp, point)?.let { warp to it } }
            .filter { it.second <= radius }
            .sortedBy { it.second }

    /**
     * Finds the waystone whose id starts with [typed]. Dashes and capitals are ignored. At least [MIN_LENGTH]
     * characters are needed, so a stray letter never matches half the server.
     */
    fun byIdPrefix(typed: String): IdMatch {
        val prefix = typed.trim().lowercase().replace("-", "")
        if (prefix.length < MIN_LENGTH) return IdMatch.None
        val matches = warpRepository.getAll().filter { it.id.toString().replace("-", "").startsWith(prefix) }
        return when (matches.size) {
            0 -> IdMatch.None
            1 -> IdMatch.Found(matches.first())
            else -> IdMatch.Ambiguous(matches.size)
        }
    }

    companion object {
        const val MIN_LENGTH = 4
    }
}
