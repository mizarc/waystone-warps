package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys

/** The language key of the short name of a co-owner permission. */
internal fun CoOwnerPermission.nameKey(): String = when (this) {
    CoOwnerPermission.ACCESS -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_ACCESS_NAME
    CoOwnerPermission.PLAYERS -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_PLAYERS_NAME
    CoOwnerPermission.RENAME -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_RENAME_NAME
    CoOwnerPermission.ICON -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_ICON_NAME
    CoOwnerPermission.SKIN -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_SKIN_NAME
    CoOwnerPermission.GROUP -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_GROUP_NAME
    CoOwnerPermission.MOVE -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_MOVE_NAME
}

/** The language key of the one-line description of a co-owner permission. */
internal fun CoOwnerPermission.loreKey(): String = when (this) {
    CoOwnerPermission.ACCESS -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_ACCESS_LORE
    CoOwnerPermission.PLAYERS -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_PLAYERS_LORE
    CoOwnerPermission.RENAME -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_RENAME_LORE
    CoOwnerPermission.ICON -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_ICON_LORE
    CoOwnerPermission.SKIN -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_SKIN_LORE
    CoOwnerPermission.GROUP -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_GROUP_LORE
    CoOwnerPermission.MOVE -> LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_MOVE_LORE
}
