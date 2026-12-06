package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpIcon
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Changes a waystone's icon. The menu itself is shared with groups, see [IconSelectionMenu]. */
class WarpIconMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp
): Menu, KoinComponent {
    private val updateWarpIcon: UpdateWarpIcon by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val localizationProvider: LocalizationProvider by inject()

    override fun open() {
        // Check if the player has permission to change the icon
        if (!PermissionHelper.canChangeIcon(player, warp.playerId, getCoOwnerPermissions.execute(warp.id, player.uniqueId))) {
            menuNavigator.goBack()
            return
        }

        IconSelectionMenu(
            player, menuNavigator, localizationProvider,
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ICON_TITLE)
        ) { icon ->
            updateWarpIcon.execute(
                editorPlayerId = player.uniqueId,
                warpId = warp.id,
                materialName = icon.type.name,
                iconMeta = icon.toIconMeta(),
                bypassOwnership = player.hasPermission("waystonewarps.bypass.icon"),
            )
        }.open()
    }
}
