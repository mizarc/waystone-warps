package dev.mizarc.waystonewarps.interaction.menus.admin

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import dev.mizarc.waystonewarps.interaction.menus.management.PlayerSearchMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.UsageText
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Instant

/**
 * What an admin can do to one waystone: teleport to it, give it to another player, delete it. Each button checks its
 * own permission node when it is clicked, so the list permission alone only lets an admin look.
 */
class AdminWaystoneMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val warp: Warp
) : Menu, KoinComponent {
    private val ops = AdminWaystoneOps()
    private val findWarps: FindWarps by inject()
    private val usageStats: UsageStats by inject()

    /** The player name the admin typed for a transfer, handed back by the search prompt. */
    private var typedName: String? = null

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    private val plainName get() = WarpNames.plain(warp.name)

    /** Only a real String is a typed name; coming back from a confirmation passes null and clears it. */
    override fun passData(data: Any?) {
        typedName = (data as? String)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override fun open() {
        // Deleted (here or elsewhere) while this menu was in the stack: back to the list
        if (findWarps.byId(warp.id) == null) {
            menuNavigator.goBack()
            return
        }
        if (!player.hasPermission(LIST_PERMISSION)) {
            player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }

        val typed = typedName
        typedName = null
        if (typed != null && confirmTransfer(typed)) return
        show()
    }

    private fun infoLines(): List<String> = listOf(
        text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_ID, warp.id.toString().take(8)),
        text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_OWNER, ops.ownerName(warp.playerId)),
        text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_LOCATION, ops.worldName(warp),
            warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString())
    ) + UsageText.lines(usageStats, warp.id, Instant.now()) { key, args -> text(key, *args.toTypedArray()) }

    private fun show() {
        if (BedrockSupport.isBedrock(player)) {
            val buttons = listOf(
                BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TELEPORT_NAME), MenuIcons.texture("user.browse.sort_nearest")) { teleport() },
                BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TRANSFER_NAME), MenuIcons.texture("config.coowners.button")) { startTransfer() },
                BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_DELETE_NAME), MenuIcons.texture("generic.no")) { startDelete() },
                BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) { menuNavigator.goBack() }
            )
            BedrockForms.menu(player, text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TITLE, WarpNames.forBedrock(warp.name)),
                infoLines().joinToString("\n"), buttons)
            return
        }

        val gui = ChestGui(3, text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TITLE, plainName))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }
        val pane = StaticPane(9, 3)
        gui.addPane(Slot.fromXY(0, 0), pane)

        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        pane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        val infoItem = ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta).name(plainName).lore(infoLines())
        pane.addItem(GuiItem(infoItem) { it.isCancelled = true }, 4, 0)

        val teleportItem = MenuIcons.item("user.browse.sort_nearest")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TELEPORT_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TELEPORT_LORE))
        pane.addItem(GuiItem(teleportItem) { teleport() }, 2, 1)

        val transferItem = MenuIcons.item("config.coowners.button")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TRANSFER_NAME), PrimaryColourPalette.INFO.color)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_TRANSFER_LORE))
        pane.addItem(GuiItem(transferItem) { startTransfer() }, 4, 1)

        val deleteItem = MenuIcons.item("generic.no")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_DELETE_NAME), PrimaryColourPalette.CANCELLED.color)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONE_DELETE_LORE))
        pane.addItem(GuiItem(deleteItem) { startDelete() }, 6, 1)

        gui.show(player)
    }

    /** True (and says so to the admin) when they may use the button's node. */
    private fun allowed(node: String): Boolean {
        if (player.hasPermission(node)) return true
        player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
        return false
    }

    private fun teleport() {
        if (!allowed(TELEPORT_PERMISSION)) return
        menuNavigator.clearMenuStack()
        player.closeInventory()
        ops.teleport(player, warp)
    }

    private fun startTransfer() {
        if (!allowed(TRANSFER_PERMISSION)) return
        // The typed name comes back through passData and open()
        menuNavigator.openMenu(PlayerSearchMenu(player, menuNavigator))
    }

    /** Asks "give X to Y?" for a typed name. Returns false (after saying why) when there is nobody of that name. */
    private fun confirmTransfer(typed: String): Boolean {
        if (!allowed(TRANSFER_PERMISSION)) return false
        val target = Bukkit.getOfflinePlayerIfCached(typed)
        if (target == null) {
            ops.send(player, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_PLAYER_UNKNOWN, typed)
            return false
        }
        val title = text(LocalizationKeys.MENU_ADMIN_WAYSTONE_CONFIRM_TRANSFER, plainName, target.name ?: typed)
        menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, title) {
            if (player.hasPermission(TRANSFER_PERMISSION)) {
                ops.transfer(player, warp, target, typed, warp.id.toString().take(8))
            }
        })
        return true
    }

    private fun startDelete() {
        if (!allowed(DELETE_PERMISSION)) return
        menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, text(LocalizationKeys.MENU_ADMIN_WAYSTONE_CONFIRM_DELETE, plainName)) {
            if (player.hasPermission(DELETE_PERMISSION)) ops.delete(player, warp)
        })
    }

    private companion object {
        const val LIST_PERMISSION = "waystonewarps.admin.waystones.list"
        const val TELEPORT_PERMISSION = "waystonewarps.admin.waystones.teleport"
        const val TRANSFER_PERMISSION = "waystonewarps.admin.waystones.transfer"
        const val DELETE_PERMISSION = "waystonewarps.admin.waystones.delete"
    }
}
