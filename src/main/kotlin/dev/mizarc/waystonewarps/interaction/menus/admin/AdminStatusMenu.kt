package dev.mizarc.waystonewarps.interaction.menus.admin

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.services.ServerStatus
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockAdminStatusMenu
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.StatusReport
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The server status (the same lines as `/ww waystones status`) in one item's lore: database and write queue, counts,
 * usage counters, backup, integrations and update checks. Read-only; the refresh button reads the numbers again.
 * Bedrock players get a form with the same text ([BedrockAdminStatusMenu]).
 */
class AdminStatusMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val serverStatus: ServerStatus by inject()

    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) BedrockAdminStatusMenu(player, menuNavigator, localizationProvider) else null
    }

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        if (!player.hasPermission(LIST_PERMISSION)) {
            player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }
        bedrockMenu?.let {
            it.open()
            return
        }

        val lines = StatusReport.lines(serverStatus.snapshot()) { key, args -> text(key, *args.toTypedArray()) }

        val gui = ChestGui(3, text(LocalizationKeys.MENU_ADMIN_STATUS_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val pane = StaticPane(9, 3)
        gui.addPane(Slot.fromXY(0, 0), pane)

        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        pane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        val infoItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.STATUS_TITLE), PrimaryColourPalette.INFO.color!!)
            .lore(lines.flatMap { wrapText(it, LORE_WIDTH) })
        pane.addItem(GuiItem(infoItem) { it.isCancelled = true }, 4, 1)

        val refreshItem = MenuIcons.item("generic.confirm")
            .name(text(LocalizationKeys.MENU_ADMIN_STATUS_REFRESH_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_STATUS_REFRESH_LORE))
        pane.addItem(GuiItem(refreshItem) { open() }, 8, 0)

        gui.show(player)
    }

    private companion object {
        const val LIST_PERMISSION = "waystonewarps.admin.waystones.list"
        const val LORE_WIDTH = 42
    }
}
