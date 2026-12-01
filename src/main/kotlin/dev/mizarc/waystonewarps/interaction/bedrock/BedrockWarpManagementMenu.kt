package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.discovery.GetWarpPlayerAccess
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.actions.notifications.IsDiscoveryNotificationEnabled
import dev.mizarc.waystonewarps.application.actions.notifications.ToggleDiscoveryNotification
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.WarpCoOwnerMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpGroupPickerMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpIconMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpPlayerMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpRenamingMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpSkinsMenu
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.getWarpMoveTool
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the waystone management menu (see WarpManagementMenu). Only the actions the player is
 * actually allowed to do are shown, so there are no greyed-out buttons.
 */
internal class BedrockWarpManagementMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val getWarpPlayerAccess: GetWarpPlayerAccess by inject()
    private val toggleLock: ToggleLock by inject()
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val isDiscoveryNotificationEnabled: IsDiscoveryNotificationEnabled by inject()
    private val toggleDiscoveryNotification: ToggleDiscoveryNotification by inject()
    private val configService: ConfigService by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun open() {
        val coOwnerIds = listCoOwners.execute(warp.id)
        val buttons = mutableListOf<BedrockForms.Button>()

        // Access mode
        val canSetServer = player.hasPermission("waystonewarps.admin.global_warp")
        val canChangeAccess = PermissionHelper.canChangeAccessControl(player, warp.playerId, coOwnerIds)
        val canToggleAccess = canChangeAccess && (warp.accessLevel != WarpAccess.GLOBAL || canSetServer)

        val (statusKey, descriptionKey) = when (warp.accessLevel) {
            WarpAccess.PRIVATE -> LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_PRIVATE to
                    LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PRIVATE
            WarpAccess.GLOBAL -> LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_GLOBAL to
                    LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_GLOBAL
            WarpAccess.PUBLIC -> LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_PUBLIC to
                    LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PUBLIC
        }
        val accessLabel = text(LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME, text(statusKey))

        if (canToggleAccess) {
            buttons.add(BedrockForms.Button("$accessLabel\n§8${text(descriptionKey)}", BedrockForms.Icons.LEVER) {
                toggleLock.execute(
                    playerId = player.uniqueId,
                    warpId = warp.id,
                    bypassOwnership = player.hasPermission("waystonewarps.bypass.access_control"),
                    canSetServer = canSetServer
                )
                open()
            })
        }

        // Players with access
        if (PermissionHelper.canManageWhitelist(player, warp.playerId, coOwnerIds)) {
            val playerCount = getWarpPlayerAccess.execute(warp.id).count() - 1
            buttons.add(BedrockForms.Button("${text(LocalizationKeys.MENU_WARP_MANAGEMENT_PLAYERS)} $playerCount", BedrockForms.Icons.PLAYER) {
                menuNavigator.openMenu(WarpPlayerMenu(player, menuNavigator, warp, localizationProvider))
            })
        }

        // Co-owners
        if (PermissionHelper.canManageCoOwners(player, warp.playerId)) {
            buttons.add(BedrockForms.Button("${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COOWNERS)} ${coOwnerIds.size}", BedrockForms.Icons.EMERALD) {
                menuNavigator.openMenu(WarpCoOwnerMenu(player, menuNavigator, warp, localizationProvider))
            })
        }

        // Rename
        val canRename = PermissionHelper.canRename(player, warp.playerId, coOwnerIds)
        if (canRename) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_MANAGEMENT_RENAME), BedrockForms.Icons.NAME_TAG) {
                menuNavigator.openMenu(WarpRenamingMenu(player, menuNavigator, warp, localizationProvider))
            })
        }

        // Icon
        if (PermissionHelper.canChangeIcon(player, warp.playerId, coOwnerIds)) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_MANAGEMENT_ICON), BedrockForms.Icons.WAYSTONE) {
                menuNavigator.openMenu(WarpIconMenu(player, menuNavigator, warp))
            })
        }

        // Skins (view only)
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_MANAGEMENT_SKINS), BedrockForms.Icons.BOOK) {
            menuNavigator.openMenu(WarpSkinsMenu(player, menuNavigator, localizationProvider))
        })

        // Group
        if (configService.warpGroupsEnabled() && canRename) {
            val currentGroup = warp.groupId?.let { id -> getAllWarpGroups.execute().firstOrNull { it.id == id } }
            val groupLabel = currentGroup?.name ?: text(LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP_NONE)
            buttons.add(BedrockForms.Button("${text(LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP)}: $groupLabel", BedrockForms.Icons.BOOK) {
                menuNavigator.openMenu(WarpGroupPickerMenu(player, menuNavigator, warp, localizationProvider))
            })
        }

        // Move
        if (PermissionHelper.canRelocate(player, warp.playerId, coOwnerIds)) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_MANAGEMENT_MOVE), BedrockForms.Icons.MOVE) {
                givePlayerMoveTool()
                player.sendActionBar(Component.text(text(LocalizationKeys.MENU_WARP_MANAGEMENT_MOVE_LORE)))
            })
        }

        // Discovery notifications, for owners and co-owners
        if (player.uniqueId == warp.playerId || coOwnerIds.contains(player.uniqueId)) {
            val enabled = isDiscoveryNotificationEnabled.execute(warp.id, player.uniqueId)
            val notificationKey = if (enabled) {
                LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_ON
            } else {
                LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_OFF
            }
            buttons.add(BedrockForms.Button(
                "${text(notificationKey)}\n§8${text(LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_LORE)}",
                BedrockForms.Icons.SIGN
            ) {
                toggleDiscoveryNotification.execute(warp.id, player.uniqueId)
                open()
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_CLOSE_NAME), BedrockForms.Icons.BACK) {
            menuNavigator.goBack()
        })

        BedrockForms.menu(
            player,
            text(LocalizationKeys.MENU_WARP_MANAGEMENT_TITLE, WarpNames.forBedrock(warp.name)),
            text(descriptionKey),
            buttons
        )
    }

    private fun givePlayerMoveTool() {
        for (item in player.inventory.contents) {
            if (item == null) continue
            if (item.itemMeta != null && item.itemMeta == getWarpMoveTool(warp).itemMeta) return
        }
        player.inventory.addItem(getWarpMoveTool(warp))
    }
}
