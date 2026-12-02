package dev.mizarc.waystonewarps.interaction.menus.admin

import dev.mizarc.waystonewarps.application.actions.groups.UpdateWarpGroupIcon
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.IconSelectionMenu
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Changes a group's icon. Only reachable from the group management menu, which is admin only. */
class WarpGroupIconMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val group: WarpGroup,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val updateWarpGroupIcon: UpdateWarpGroupIcon by inject()

    override fun open() {
        IconSelectionMenu(
            player, menuNavigator, localizationProvider,
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_ICON_TITLE)
        ) { icon ->
            updateWarpGroupIcon.execute(group.id, icon.type.name, icon.toIconMeta())
        }.open()
    }
}
