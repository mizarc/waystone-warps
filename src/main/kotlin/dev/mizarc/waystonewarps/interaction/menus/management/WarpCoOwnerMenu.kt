package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.coowner.AddCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.coowner.OwnerTransferWarp
import dev.mizarc.waystonewarps.application.actions.coowner.RemoveCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.SetCoOwnerPermission
import dev.mizarc.waystonewarps.application.actions.discovery.GetWarpPlayerAccess
import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.application.results.OwnerTransferResult
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpCoOwnerMenu
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.createHead
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

/**
 * Lets the owner of a waystone choose co-owners. Co-owners can edit the waystone but cannot destroy it or
 * appoint other co-owners.
 */
class WarpCoOwnerMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val editor = CoOwnerEditor(player, warp, localizationProvider)
    private val listCoOwners: ListCoOwners by inject()

    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) {
            BedrockWarpCoOwnerMenu(player, menuNavigator, warp, localizationProvider, editor)
        } else {
            null
        }
    }

    override fun open() {
        if (!editor.canManage()) {
            player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }

        bedrockMenu?.let {
            it.open()
            return
        }

        val gui = ChestGui(6, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Outline
        val outlinePane = OutlinePane(9, 5)
        val dividerItem = MenuIcons.item("generic.border").name(" ")
        outlinePane.applyMask(Mask(
            "111111111",
            "100000001",
            "100000001",
            "100000001",
            "111111111"
        ))
        outlinePane.addItem(GuiItem(dividerItem) { it.isCancelled = true })
        outlinePane.setRepeat(true)
        gui.addPane(Slot.fromXY(0, 1), outlinePane)

        // Controls
        val controlsPane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        val backItem = MenuIcons.item("generic.back")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME),
                PrimaryColourPalette.CANCELLED.color!!)
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        val addItem = MenuIcons.item("config.coowners.add")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_ITEM_ADD_NAME))
            .lore(wrapText(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_ITEM_ADD_LORE), 32))
        controlsPane.addItem(GuiItem(addItem) {
            menuNavigator.openMenu(WarpCoOwnerAddMenu(player, menuNavigator, warp, localizationProvider, editor))
        }, 1, 0)

        // Giving the waystone away (owner only, `owner_transfer`)
        if (editor.canTransfer()) {
            val transferItem = MenuIcons.item("config.coowners.button")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_ITEM_TRANSFER_NAME))
                .lore(wrapText(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_ITEM_TRANSFER_LORE), 32))
            controlsPane.addItem(GuiItem(transferItem) {
                menuNavigator.openMenu(WarpTransferMenu(player, menuNavigator, localizationProvider, editor))
            }, 8, 0)
        }

        // Current co-owners, click one to choose what they may do (or remove them). Only the first 21 fit on screen.
        val coOwners = listCoOwners.execute(warp.id)
            .map { Bukkit.getOfflinePlayer(it) }
            .sortedBy { it.name }
            .take(21)

        val coOwnerPane = OutlinePane(7, 3)
        for (coOwner in coOwners) {
            val coOwnerItem = createHead(coOwner)
                .name(coOwner.name ?: "?")
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_COOWNER_ITEM_PLAYER_LORE_PERMISSIONS))
            coOwnerPane.addItem(GuiItem(coOwnerItem) {
                menuNavigator.openMenu(
                    WarpCoOwnerPermissionsMenu(player, menuNavigator, warp, localizationProvider, editor, coOwner.uniqueId)
                )
            })
        }
        gui.addPane(Slot.fromXY(1, 2), coOwnerPane)

        gui.show(player)
    }
}

/**
 * Adding and removing co-owners with feedback to the player. Shared by the Java and Bedrock menus.
 */
class CoOwnerEditor(
    private val player: Player,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val addCoOwner: AddCoOwner by inject()
    private val removeCoOwner: RemoveCoOwner by inject()
    private val setCoOwnerPermission: SetCoOwnerPermission by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val getWarpPlayerAccess: GetWarpPlayerAccess by inject()
    private val ownerTransferWarp: OwnerTransferWarp by inject()
    private val configService: ConfigService by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    private val isAdmin: Boolean get() = player.hasPermission("waystonewarps.bypass.manage_players")

    fun canManage(): Boolean = PermissionHelper.canManageCoOwners(player, warp.playerId)

    /**
     * Players who have discovered the waystone and could be made co-owners, sorted by name.
     */
    fun eligiblePlayers(): List<OfflinePlayer> {
        val coOwners = listCoOwners.execute(warp.id)
        return getWarpPlayerAccess.execute(warp.id)
            .filter { it != warp.playerId && it !in coOwners }
            .map { Bukkit.getOfflinePlayer(it) }
            .sortedBy { it.name ?: "" }
    }

    fun add(target: OfflinePlayer) {
        val targetName = target.name ?: "?"
        when (addCoOwner.execute(player.uniqueId, warp.id, target.uniqueId, isAdmin)) {
            CoOwnerResult.SUCCESS -> {
                player.sendMessage(Component.text(text(LocalizationKeys.FEEDBACK_COOWNER_ADDED, targetName, warp.name))
                    .color(PrimaryColourPalette.SUCCESS.color))
                Bukkit.getPlayer(target.uniqueId)?.sendMessage(
                    Component.text(localizationProvider.get(target.uniqueId, LocalizationKeys.FEEDBACK_COOWNER_ADDED_TARGET,
                        player.name, warp.name)).color(PrimaryColourPalette.INFO.color)
                )
            }
            CoOwnerResult.TARGET_IS_OWNER -> fail(LocalizationKeys.FEEDBACK_COOWNER_IS_OWNER, targetName)
            CoOwnerResult.ALREADY_CO_OWNER -> fail(LocalizationKeys.FEEDBACK_COOWNER_ALREADY, targetName)
            CoOwnerResult.NOT_DISCOVERED -> fail(LocalizationKeys.FEEDBACK_COOWNER_NOT_DISCOVERED, targetName)
            CoOwnerResult.NOT_AUTHORIZED -> fail(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            else -> fail(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)
        }
    }

    /** Giving the waystone away is for the owner only (admins use `/ww waystones transfer`) and needs `owner_transfer`. */
    fun canTransfer(): Boolean = player.uniqueId == warp.playerId && configService.isOwnerTransferEnabled()

    /** Co-owners and players who discovered the waystone, sorted by name. */
    fun transferCandidates(): List<OfflinePlayer> = ownerTransferWarp.candidates(warp.id)
        .map { Bukkit.getOfflinePlayer(it) }
        .sortedBy { it.name ?: "" }

    /** The question the confirmation shows. */
    fun transferQuestion(target: OfflinePlayer): String =
        text(LocalizationKeys.MENU_WARP_TRANSFER_CONFIRM, warp.name, target.name ?: "?")

    /** Gives the waystone away. Returns true when it is no longer the player's, so the menus must close. */
    fun transfer(target: OfflinePlayer): Boolean {
        val targetName = target.name ?: "?"
        val waystoneName = warp.name
        when (ownerTransferWarp.execute(player.uniqueId, warp.id, target.uniqueId)) {
            is OwnerTransferResult.Success -> {
                player.sendMessage(Component.text(text(LocalizationKeys.FEEDBACK_TRANSFER_DONE, waystoneName, targetName))
                    .color(PrimaryColourPalette.SUCCESS.color))
                Bukkit.getPlayer(target.uniqueId)?.sendMessage(
                    Component.text(localizationProvider.get(target.uniqueId, LocalizationKeys.FEEDBACK_TRANSFER_RECEIVED,
                        player.name, waystoneName)).color(PrimaryColourPalette.INFO.color)
                )
                return true
            }
            OwnerTransferResult.NameTaken -> fail(LocalizationKeys.FEEDBACK_TRANSFER_NAME_TAKEN, targetName, waystoneName)
            OwnerTransferResult.NotEligible -> fail(LocalizationKeys.FEEDBACK_TRANSFER_NOT_ELIGIBLE, targetName)
            OwnerTransferResult.Disabled -> fail(LocalizationKeys.FEEDBACK_TRANSFER_DISABLED)
            OwnerTransferResult.NotOwner -> fail(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            OwnerTransferResult.SameOwner, OwnerTransferResult.WarpNotFound -> fail(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)
        }
        return false
    }

    fun remove(targetId: UUID) {
        val targetName = Bukkit.getOfflinePlayer(targetId).name ?: "?"
        when (removeCoOwner.execute(player.uniqueId, warp.id, targetId, isAdmin)) {
            CoOwnerResult.SUCCESS -> player.sendMessage(
                Component.text(text(LocalizationKeys.FEEDBACK_COOWNER_REMOVED, targetName, warp.name))
                    .color(PrimaryColourPalette.SUCCESS.color)
            )
            CoOwnerResult.NOT_AUTHORIZED -> fail(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            else -> fail(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)
        }
    }

    /** What the co-owner may do on this waystone right now. */
    fun permissionsOf(targetId: UUID): CoOwnerPermissions = getCoOwnerPermissions.execute(warp.id, targetId)

    /** Turns one permission of a co-owner on or off. */
    fun toggle(targetId: UUID, permission: CoOwnerPermission) {
        when (setCoOwnerPermission.toggle(player.uniqueId, warp.id, targetId, permission, isAdmin)) {
            CoOwnerResult.SUCCESS -> Unit // the menu shows the new state
            CoOwnerResult.NOT_AUTHORIZED -> fail(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            else -> fail(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)
        }
    }

    /** Replaces everything the co-owner may do. */
    fun setPermissions(targetId: UUID, permissions: CoOwnerPermissions) {
        val targetName = Bukkit.getOfflinePlayer(targetId).name ?: "?"
        when (setCoOwnerPermission.execute(player.uniqueId, warp.id, targetId, permissions, isAdmin)) {
            CoOwnerResult.SUCCESS -> player.sendMessage(
                Component.text(text(LocalizationKeys.FEEDBACK_COOWNER_PERMISSIONS_SAVED, targetName, warp.name))
                    .color(PrimaryColourPalette.SUCCESS.color)
            )
            CoOwnerResult.NOT_AUTHORIZED -> fail(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)
            else -> fail(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)
        }
    }

    private fun fail(key: String, vararg args: Any?) {
        player.sendMessage(Component.text(text(key, *args)).color(PrimaryColourPalette.FAILED.color))
    }
}
