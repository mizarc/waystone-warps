package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.interaction.utils.SkinIcons
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.discovery.GetWarpPlayerAccess
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.actions.notifications.IsDiscoveryNotificationEnabled
import dev.mizarc.waystonewarps.application.actions.notifications.ToggleDiscoveryNotification
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpManagementMenu
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.iconItem
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.UsageText
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import dev.mizarc.waystonewarps.interaction.utils.getWarpMoveTool
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import java.time.Instant
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpManagementMenu(private val player: Player, private val menuNavigator: MenuNavigator,
                         private val warp: Warp): Menu, KoinComponent {
    private val getWarpPlayerAccess: GetWarpPlayerAccess by inject()
    private val toggleLock: ToggleLock by inject()
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val localizationProvider: LocalizationProvider by inject()
    private val configService: ConfigService by inject()
    private val skinCatalogSource: SkinCatalogSource by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val isDiscoveryNotificationEnabled: IsDiscoveryNotificationEnabled by inject()
    private val toggleDiscoveryNotification: ToggleDiscoveryNotification by inject()
    private val usageStats: UsageStats by inject()

    // Bedrock players get a native form instead of the inventory menu
    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) {
            BedrockWarpManagementMenu(player, menuNavigator, warp, localizationProvider)
        } else {
            null
        }
    }

    override fun open() {
        bedrockMenu?.let {
            it.open()
            return
        }

        val coOwnerIds = listCoOwners.execute(warp.id)
        // What this player may do as a co-owner (nothing, if they are not one)
        val granted = getCoOwnerPermissions.execute(warp.id, player.uniqueId)
        val title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_TITLE, warp.name)
        val gui = ChestGui(1, title)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val pane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), pane)

        // Add privacy modes
        val canChangeAccess = PermissionHelper.canChangeAccessControl(player, warp.playerId, granted)
        val canSetServer = player.hasPermission("waystonewarps.admin.global_warp")
        // GLOBAL warps can only be toggled by someone who has the permission
        val canToggleAccess = canChangeAccess && (warp.accessLevel != WarpAccess.GLOBAL || canSetServer)

        fun buildAccessLabel(statusText: String, statusColor: TextColor): Component {
            val accessName = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME)
            val accessParts = accessName.split("{0}")
            return Component.text()
                .append(Component.text(accessParts[0].trimEnd(), PrimaryColourPalette.PRIMARY.color!!).decoration(TextDecoration.ITALIC, false))
                .append(Component.text(" "))
                .append(Component.text(statusText, statusColor).decoration(TextDecoration.ITALIC, false))
                .append(if (accessParts.size > 1) Component.text(accessParts[1].trimStart()) else Component.empty())
                .build()
        }

        val privacyIcon: ItemStack = when (warp.accessLevel) {
            WarpAccess.PRIVATE -> {
                val item = MenuIcons.item("config.access.private").name(
                    buildAccessLabel(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_PRIVATE),
                        PrimaryColourPalette.CANCELLED.color!!
                    )
                )
                if (canToggleAccess) {
                    item.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PRIVATE))
                } else {
                    item.lore(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PRIVATE),
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_NO_PERM)
                    )
                }
                item
            }
            WarpAccess.GLOBAL -> {
                val item = MenuIcons.item("config.access.global").name(
                    buildAccessLabel(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_GLOBAL),
                        TextColor.color(255, 215, 0)
                    )
                )
                if (canToggleAccess) {
                    item.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_GLOBAL))
                } else {
                    item.lore(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_GLOBAL),
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_NO_PERM)
                    )
                }
                item
            }
            WarpAccess.PUBLIC -> {
                val item = MenuIcons.item("config.access.public").name(
                    buildAccessLabel(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_NAME_PUBLIC),
                        PrimaryColourPalette.SUCCESS.color!!
                    )
                )
                if (canToggleAccess) {
                    item.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PUBLIC))
                } else {
                    item.lore(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_PUBLIC),
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ACCESS_LORE_NO_PERM)
                    )
                }
                item
            }
        }
        val guiPrivacyItem = GuiItem(privacyIcon) {
            if (canToggleAccess) {
                toggleLock.execute(
                    playerId = player.uniqueId,
                    warpId = warp.id,
                    bypassOwnership = player.hasPermission("waystonewarps.bypass.access_control"),
                    canSetServer = canSetServer
                )
                open()
            }
        }
        pane.addItem(guiPrivacyItem, 0, 0)

        // Add player count icon
        val canManageWhitelist = PermissionHelper.canManageWhitelist(player, warp.playerId, granted)
        val playerCount = getWarpPlayerAccess.execute(warp.id).count() - 1
        val playerCountItem = MenuIcons.item("config.players.button")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_PLAYERS))
        if (canManageWhitelist) {
            playerCountItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_PLAYERS_LORE, playerCount.toString()))
        } else {
            playerCountItem.lore(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_PLAYERS_LORE, playerCount.toString()),
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            )
        }
        val guiPlayerCountItem = GuiItem(playerCountItem) {
            if (canManageWhitelist) {
                menuNavigator.openMenu(WarpPlayerMenu(player, menuNavigator, warp, localizationProvider))
            }
        }
        pane.addItem(guiPlayerCountItem, 1, 0)

        // Add renaming icon
        val canRename = PermissionHelper.canRename(player, warp.playerId, granted)
        val renamingItem = MenuIcons.item("config.rename")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_RENAME))
        if (canRename) {
            renamingItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_RENAME_LORE))
        } else {
            renamingItem.lore(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_RENAME_LORE),
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            )
        }
        val guiRenamingItem = GuiItem(renamingItem) {
            if (canRename) {
                menuNavigator.openMenu(WarpRenamingMenu(player, menuNavigator, warp, localizationProvider))
            }
        }
        pane.addItem(guiRenamingItem, 3, 0)

        // Add icon editor button
        val canChangeIcon = PermissionHelper.canChangeIcon(player, warp.playerId, granted)
        val iconEditorItem = ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta)
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ICON))
        if (canChangeIcon) {
            iconEditorItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ICON_LORE))
        } else {
            iconEditorItem.lore(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_ICON_LORE),
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            )
        }
        // This item shows the waystone itself, so it also carries how often it is used (owner and co-owners only)
        if (player.uniqueId == warp.playerId || coOwnerIds.contains(player.uniqueId)) {
            val usageLines = UsageText.lines(usageStats, warp.id, Instant.now()) { key, args ->
                localizationProvider.get(player.uniqueId, key, *args.toTypedArray())
            }
            for (line in usageLines) iconEditorItem.lore(line)
        }
        val guiIconEditorItem = GuiItem(iconEditorItem) {
            if (canChangeIcon) {
                menuNavigator.openMenu(WarpIconMenu(player, menuNavigator, warp))
            }
        }
        pane.addItem(guiIconEditorItem, 4, 0)

        // Add skins menu
        val canChangeSkin = PermissionHelper.canChangeSkin(player, warp.playerId, granted)
        val skinViewItem = ItemStack(SkinIcons.material(skinCatalogSource.catalog, warp.block))
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_SKINS))
        if (canChangeSkin) {
            skinViewItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_SKINS_LORE))
        } else {
            skinViewItem.lore(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_SKINS_LORE),
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            )
        }
        val guiSkinViewItem = GuiItem(skinViewItem) {
            if (canChangeSkin) {
                menuNavigator.openMenu(WarpSkinsMenu(player, menuNavigator, localizationProvider, warp))
            }
        }
        pane.addItem(guiSkinViewItem, 5, 0)

        // Add group assignment button
        if (configService.warpGroupsEnabled()) {
            val currentGroup = warp.groupId?.let { getAllWarpGroups.execute().firstOrNull { g -> g.id == it } }
            val groupLabel = currentGroup?.name
                ?: localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP_NONE)
            val canAssignGroup = PermissionHelper.canAssignGroup(player, warp.playerId, granted)
            // Shows the group's own icon, and the generic button only while the waystone has no group
            val groupItem = (currentGroup?.iconItem() ?: MenuIcons.item("config.group"))
                .name("${localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP)}: $groupLabel")
            if (canAssignGroup) {
                groupItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP_LORE))
            } else {
                groupItem.lore(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_GROUP_LORE),
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
                )
            }
            val guiGroupItem = GuiItem(groupItem) {
                if (canAssignGroup) {
                    menuNavigator.openMenu(WarpGroupPickerMenu(player, menuNavigator, warp, localizationProvider))
                }
            }
            pane.addItem(guiGroupItem, 6, 0)
        }

        // Add move icon
        val canRelocate = PermissionHelper.canRelocate(player, warp.playerId, granted)
        val moveItem = MenuIcons.item("config.move")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_MOVE))
        if (canRelocate) {
            moveItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_MOVE_LORE))
        } else {
            moveItem.lore(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_MOVE_LORE),
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            )
        }
        val guiMoveItem = GuiItem(moveItem) {
            if (canRelocate) {
                givePlayerMoveTool(player)
            }
        }
        pane.addItem(guiMoveItem, 8, 0)

        // Add co-owner button (only the owner can appoint co-owners)
        val canManageCoOwners = PermissionHelper.canManageCoOwners(player, warp.playerId)
        val coOwnerItem = MenuIcons.item("config.coowners.button")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COOWNERS))
        if (canManageCoOwners) {
            coOwnerItem.lore(wrapText(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COOWNERS_LORE, coOwnerIds.size.toString()),
                LORE_WIDTH
            ))
        } else {
            coOwnerItem.lore(
                wrapText(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COOWNERS_LORE, coOwnerIds.size.toString()),
                    LORE_WIDTH
                ) + wrapText(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION),
                    LORE_WIDTH
                )
            )
        }
        val guiCoOwnerItem = GuiItem(coOwnerItem) {
            if (canManageCoOwners) {
                menuNavigator.openMenu(WarpCoOwnerMenu(player, menuNavigator, warp, localizationProvider))
            }
        }
        pane.addItem(guiCoOwnerItem, 2, 0)

        // Add discovery notification toggle (owner and co-owners)
        if (player.uniqueId == warp.playerId || coOwnerIds.contains(player.uniqueId)) {
            val notificationsEnabled = isDiscoveryNotificationEnabled.execute(warp.id, player.uniqueId)
            val notificationKey = if (notificationsEnabled) {
                LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_ON
            } else {
                LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_OFF
            }
            val notificationItem = MenuIcons.item(if (notificationsEnabled) "config.notifications.on" else "config.notifications.off")
                .name(localizationProvider.get(player.uniqueId, notificationKey))
                .lore(wrapText(
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_NOTIFICATIONS_LORE),
                    LORE_WIDTH
                ))
            val guiNotificationItem = GuiItem(notificationItem) {
                toggleDiscoveryNotification.execute(warp.id, player.uniqueId)
                open()
            }
            pane.addItem(guiNotificationItem, 7, 0)
        }

        gui.show(player)
    }

    private fun givePlayerMoveTool(player: Player) {
        for (item in player.inventory.contents) {
            if (item == null) continue
            if (item.itemMeta != null && item.itemMeta == getWarpMoveTool(warp).itemMeta) {
                return
            }
        }
        player.inventory.addItem(getWarpMoveTool(warp))
    }

    private companion object {
        // Longest line of wrapped lore, in characters, for the items this menu adds
        const val LORE_WIDTH = 32
    }
}
