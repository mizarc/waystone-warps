package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.util.UUID

/**
 * Orders waystones for a list: favourites first, then everything else, each group alphabetical (ignoring colour
 * codes and capitalisation). A favourite only appears once, in the favourites part.
 */
fun sortFavouritesFirst(warps: Collection<Warp>, favouriteIds: Set<UUID>): List<Warp> {
    val alphabetical = compareBy<Warp, String>(String.CASE_INSENSITIVE_ORDER) { WarpNames.plain(it.name) }
    val (favourites, others) = warps.distinctBy { it.id }.partition { it.id in favouriteIds }
    return favourites.sortedWith(alphabetical) + others.sortedWith(alphabetical)
}
