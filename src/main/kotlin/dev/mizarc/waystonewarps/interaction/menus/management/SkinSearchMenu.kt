package dev.mizarc.waystonewarps.interaction.menus.management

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
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType

/**
 * Asks for a search for the skin and pack lists. Confirming goes back to the list with the typed text as data (an
 * empty text clears the search). Closing or cancelling goes back with no data, which the list ignores, so an
 * active search is kept.
 *
 * @param current the search that is active now, offered as the starting text on Bedrock.
 */
class SkinSearchMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val current: String
): Menu {
    private fun text(key: String) = localizationProvider.get(player.uniqueId, key)

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            BedrockForms.input(
                player = player,
                title = text(LocalizationKeys.MENU_WARP_SKINS_SEARCH_TITLE),
                label = text(LocalizationKeys.MENU_WARP_SKINS_ITEM_SEARCH_LORE_1) + "\n§8" +
                    text(LocalizationKeys.MENU_WARP_SKINS_ITEM_SEARCH_LORE_2),
                placeholder = text(LocalizationKeys.BEDROCK_FILTER_SEARCH_PLACEHOLDER),
                default = current,
                onCancel = { menuNavigator.goBack() }
            ) { input -> menuNavigator.goBackWithData(input) }
            return
        }

        val gui = AnvilGui(text(LocalizationKeys.MENU_WARP_SKINS_SEARCH_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val firstPane = StaticPane(1, 1)
        val headItem = MenuIcons.item("java.anvil.skin_search").name("")
        firstPane.addItem(GuiItem(headItem) { guiEvent -> guiEvent.isCancelled = true }, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        val thirdPane = StaticPane(1, 1)
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!)
        thirdPane.addItem(GuiItem(confirmItem) { _ -> menuNavigator.goBackWithData(gui.renameText ?: "") }, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0, 0), thirdPane)

        gui.show(player)
    }
}
