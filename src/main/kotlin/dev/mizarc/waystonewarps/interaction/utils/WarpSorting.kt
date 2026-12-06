package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.positioning.distanceInBlocks
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.time.Instant
import java.util.UUID

/**
 * Orders waystones for a list: favourites first, then everything else, each group alphabetical (ignoring colour
 * codes and capitalisation). A favourite only appears once, in the favourites part.
 */
fun sortFavouritesFirst(warps: Collection<Warp>, favouriteIds: Set<UUID>): List<Warp> {
    val (favourites, others) = warps.distinctBy { it.id }.partition { it.id in favouriteIds }
    return favourites.sortedWith(alphabetical()) + others.sortedWith(alphabetical())
}

private fun alphabetical(): Comparator<Warp> =
    compareBy<Warp, String>(String.CASE_INSENSITIVE_ORDER) { WarpNames.plain(it.name) }

/** The ways the waystone list can be ordered. The first one is what the list always used. */
enum class WarpSortMode {
    /** Favourites on top, then everything else, each part A-Z. */
    FAVOURITES_FIRST,

    /** The waystones the player teleported to most recently first, then the ones never used, A-Z. */
    RECENT,

    /** The closest waystones in the player's current world first, then other worlds, A-Z. */
    NEAREST;

    fun next(): WarpSortMode = entries[(ordinal + 1) % entries.size]
    fun previous(): WarpSortMode = entries[(ordinal + entries.size - 1) % entries.size]
}

/**
 * When each waystone was last teleported to. A discovery that was never used to teleport has the same time for both
 * "discovered" and "last visited", and is left out so it counts as never used.
 */
fun recentVisits(discoveries: Collection<Discovery>): Map<UUID, Instant> =
    discoveries.filter { it.lastVisitedTime.isAfter(it.discoveredTime) }
        .associate { it.warpId to it.lastVisitedTime }

/**
 * Orders waystones by [mode]. [FAVOURITES_FIRST][WarpSortMode.FAVOURITES_FIRST] is [sortFavouritesFirst]. The other
 * modes put the waystones that have no value for that ordering (never used, or in another world) last, A-Z.
 * [NEAREST][WarpSortMode.NEAREST] without an [origin] falls back to the default order.
 */
fun sortWarps(
    warps: Collection<Warp>,
    favouriteIds: Set<UUID>,
    mode: WarpSortMode,
    visits: Map<UUID, Instant>,
    origin: WorldPoint?
): List<Warp> {
    val unique = warps.distinctBy { it.id }
    return when {
        mode == WarpSortMode.RECENT -> {
            val (used, unused) = unique.partition { it.id in visits }
            used.sortedWith(
                compareByDescending<Warp> { visits.getValue(it.id) }.then(alphabetical())
            ) + unused.sortedWith(alphabetical())
        }
        mode == WarpSortMode.NEAREST && origin != null -> {
            val withDistance = unique.map { it to distanceInBlocks(it, origin) }
            val near = withDistance.filter { it.second != null }
            val far = withDistance.filter { it.second == null }.map { it.first }
            val closestFirst = Comparator<Pair<Warp, Double?>> { a, b ->
                val byDistance = a.second!!.compareTo(b.second!!)
                if (byDistance != 0) byDistance else alphabetical().compare(a.first, b.first)
            }
            near.sortedWith(closestFirst).map { it.first } + far.sortedWith(alphabetical())
        }
        else -> sortFavouritesFirst(unique, favouriteIds)
    }
}
