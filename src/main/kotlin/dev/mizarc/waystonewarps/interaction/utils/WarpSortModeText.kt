package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys

/** The localization key holding this ordering's display name. */
fun WarpSortMode.nameKey(): String = when (this) {
    WarpSortMode.FAVOURITES_FIRST -> LocalizationKeys.MENU_WARP_SORT_FAVOURITES
    WarpSortMode.RECENT -> LocalizationKeys.MENU_WARP_SORT_RECENT
    WarpSortMode.NEAREST -> LocalizationKeys.MENU_WARP_SORT_NEAREST
}

/** The icons.yml key holding this ordering's icon. */
fun WarpSortMode.iconKey(): String = when (this) {
    WarpSortMode.FAVOURITES_FIRST -> "user.browse.sort_favourites"
    WarpSortMode.RECENT -> "user.browse.sort_recent"
    WarpSortMode.NEAREST -> "user.browse.sort_nearest"
}
