package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.management.GetAllWarpSkins
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpSkinsMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
): Menu, KoinComponent {
    private val getAllWarpSkins: GetAllWarpSkins by inject()

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        // Create menu
        val gui = ChestGui(3, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Add divider pane
        val dividerPane = StaticPane(1, 3)
        val dividerItem = MenuIcons.item("generic.border").name(" ")
        val guiDividerItem = GuiItem(dividerItem) { guiEvent -> guiEvent.isCancelled = true }
        for (i in 0..2) {
            dividerPane.addItem(guiDividerItem, 0, i)
        }
        gui.addPane(Slot.fromXY(1, 0), dividerPane)

        // Add back menu item
        val navigationPane = StaticPane(1, 3)
        gui.addPane(Slot.fromXY(0, 0), navigationPane)
        val backItem = MenuIcons.item("generic.back")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        val backGuiItem = GuiItem(backItem) { menuNavigator.goBack() }
        navigationPane.addItem(backGuiItem, 0, 0)

        // Add tooltip menu item
        val tooltipItem = MenuIcons.item("generic.info")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_1))
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_2))
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_3))
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_4))
        val tooltipGuiItem = GuiItem(tooltipItem) { guiEvent -> guiEvent.isCancelled = true }
        navigationPane.addItem(tooltipGuiItem, 0, 2)

        // Display list of blocks
        displayBlockList(gui)

        gui.show(player)
    }

    private fun displayBlockList(gui: ChestGui) {
        val blocks = getAllWarpSkins.execute().mapNotNull { it -> runCatching { Material.valueOf(it) }.getOrNull() }

        val blockListPane = OutlinePane(7, 3)
        for (block in blocks) {
            val blockItem = ItemStack(block)
            val blockGuiItem = GuiItem(blockItem) { guiEvent -> guiEvent.isCancelled = true }
            blockListPane.addItem(blockGuiItem)
        }
        gui.addPane(Slot.fromXY(2, 0), blockListPane)
    }

    /** Bedrock players see the tooltip and the list of skin blocks as text. */
    private fun openBedrockForm() {
        fun text(key: String) = localizationProvider.get(player.uniqueId, key)

        val blockNames = getAllWarpSkins.execute()
            .mapNotNull { name -> runCatching { Material.valueOf(name) }.getOrNull() }
            .joinToString("\n") { "• ${BedrockForms.prettyName(it)}" }

        val content = listOf(
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_1),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_2),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_3),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_4)
        ).joinToString("\n") + "\n\n" + blockNames

        BedrockForms.menu(
            player,
            text(LocalizationKeys.MENU_WARP_SKINS_TITLE),
            content,
            listOf(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
                menuNavigator.goBack()
            })
        )
    }
}
