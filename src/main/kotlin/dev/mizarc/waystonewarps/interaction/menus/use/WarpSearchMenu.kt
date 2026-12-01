package dev.mizarc.waystonewarps.interaction.menus.use

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpSearchMenu(
    private val player: Player, 
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
): Menu, KoinComponent {

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            BedrockForms.input(
                player = player,
                title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_SEARCH_TITLE),
                label = localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_FILTER_SEARCH),
                onCancel = { menuNavigator.goBack() }
            ) { input -> menuNavigator.goBackWithData(input) }
            return
        }

        // Create menu
        val gui = AnvilGui(localizationProvider.get(
            player.uniqueId, 
            LocalizationKeys.MENU_WARP_SEARCH_TITLE
        ))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Add lodestone menu item
        val firstPane = StaticPane(1, 1)
        val headItem = ItemStack(Material.LODESTONE).name("")
        val guiHeadItem = GuiItem(headItem) { guiEvent -> guiEvent.isCancelled = true }
        firstPane.addItem(guiHeadItem, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        // Add confirm menu item.
        val thirdPane = StaticPane(1, 1)
        val confirmItem = ItemStack(Material.NETHER_STAR).name(
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!
        )
        val confirmGuiItem = GuiItem(confirmItem) { _ ->
            menuNavigator.goBackWithData(gui.renameText)
        }
        thirdPane.addItem(confirmGuiItem, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0, 0), thirdPane)

        gui.show(player)
    }
}