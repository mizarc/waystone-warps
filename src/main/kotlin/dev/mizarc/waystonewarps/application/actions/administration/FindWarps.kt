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

    /** Which waystones the admin menu lists. */
    enum class BrowseScope { ALL, THIS_WORLD, NEAR }

    /** One waystone in the admin menu, with how far it is from the viewer when it is in their world. */
    data class BrowseEntry(val warp: Warp, val distance: Double?)

    /** The waystone with exactly this id, if it still exists. */
    fun byId(id: UUID): Warp? = warpRepository.getById(id)

    /**
     * The waystones for the admin menu. Every word of [query] must match the plain name, the owner's name
     * ([ownerName]) or the start of the id (only words of at least [MIN_LENGTH] characters count for ids). Sorted by
     * name, then owner; [BrowseScope.NEAR] (waystones within [radius] blocks of [origin]) is sorted by distance.
     * Without an [origin] the scope falls back to everything.
     */
    fun browse(
        query: String,
        scope: BrowseScope,
        origin: WorldPoint?,
        radius: Double,
        ownerName: (UUID) -> String?
    ): List<BrowseEntry> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val found = warpRepository.getAll().mapNotNull { warp ->
            val distance = origin?.let { distanceInBlocks(warp, it) }
            val inScope = when (scope) {
                BrowseScope.ALL -> true
                BrowseScope.THIS_WORLD -> origin == null || warp.worldId == origin.worldId
                BrowseScope.NEAR -> origin == null || (distance != null && distance <= radius)
            }
            if (!inScope) return@mapNotNull null
            if (words.isNotEmpty()) {
                val plainName = WarpNames.plain(warp.name).lowercase()
                val owner = (ownerName(warp.playerId) ?: "").lowercase()
                val id = warp.id.toString().replace("-", "")
                val matchesAll = words.all { word ->
                    val idWord = word.replace("-", "")
                    word in plainName || word in owner || (idWord.length >= MIN_LENGTH && id.startsWith(idWord))
                }
                if (!matchesAll) return@mapNotNull null
            }
            BrowseEntry(warp, distance)
        }
        val owners = HashMap<UUID, String>()
        fun owner(entry: BrowseEntry) = owners.getOrPut(entry.warp.playerId) { (ownerName(entry.warp.playerId) ?: "").lowercase() }
        val byName = compareBy<BrowseEntry>({ WarpNames.plain(it.warp.name).lowercase() }, { owner(it) }, { it.warp.id })
        return if (scope == BrowseScope.NEAR && origin != null) {
            found.sortedWith(compareBy<BrowseEntry> { it.distance ?: Double.MAX_VALUE }.then(byName))
        } else {
            found.sortedWith(byName)
        }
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

        /** How far "near me" reaches in the admin menu, in blocks. */
        const val NEAR_RADIUS = 100.0
    }
}
