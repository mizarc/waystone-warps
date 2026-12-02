package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.FurnaceGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.IconPicker
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.heldItem
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack

/**
 * The menu for choosing an icon from an item, used for both waystones and groups. Java players drop an item into a
 * furnace slot, Bedrock players hold the item and tap a button.
 *
 * @param title The title shown on the menu.
 * @param onSelect Called with the chosen item when the player confirms.
 */
class IconSelectionMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val title: String,
    private val onSelect: (ItemStack) -> Unit
) : Menu {
    private fun text(key: String) = localizationProvider.get(player.uniqueId, key)

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        val gui = FurnaceGui(title)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }

        // Info paper
        val fuelPane = StaticPane(1, 1)
        val paperItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_WARP_ICON_INFO_ITEM_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_WARP_ICON_INFO_ITEM_LORE))
        fuelPane.addItem(GuiItem(paperItem) { guiEvent -> guiEvent.isCancelled = true }, 0, 0)
        gui.fuelComponent.addPane(Slot.fromXY(0, 0), fuelPane)

        // The slot the new icon goes in
        val picker = IconPicker(player) { gui.update() }
        gui.ingredientComponent.addPane(Slot.fromXY(0, 0), picker.pane)

        // Confirm
        val outputPane = StaticPane(1, 1)
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!)
        outputPane.addItem(GuiItem(confirmItem) { guiEvent ->
            guiEvent.isCancelled = true
            picker.selected?.let(onSelect)
            menuNavigator.goBack()
        }, 0, 0)
        gui.outputComponent.addPane(Slot.fromXY(0, 0), outputPane)
        gui.show(player)
    }

    /** Bedrock players can't drag an item into a slot, so they hold the item they want and tap a button instead. */
    private fun openBedrockForm() {
        val buttons = listOf(
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_ICON_USE_HELD), MenuIcons.texture("bedrock.use_held_item")) {
                val held = player.heldItem()
                if (held == null) {
                    player.sendActionBar(Component.text(text(LocalizationKeys.BEDROCK_ICON_EMPTY_HAND))
                        .color(PrimaryColourPalette.FAILED.color))
                    openBedrockForm()
                } else {
                    onSelect(held)
                    menuNavigator.goBack()
                }
            },
            BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
                menuNavigator.goBack()
            }
        )
        BedrockForms.menu(player, title, text(LocalizationKeys.BEDROCK_ICON_INSTRUCTIONS), buttons)
    }
}
