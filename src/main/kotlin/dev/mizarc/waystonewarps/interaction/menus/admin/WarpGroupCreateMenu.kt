package dev.mizarc.waystonewarps.interaction.menus.admin

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import IconMeta
import dev.mizarc.waystonewarps.application.actions.groups.CreateWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.CreateWarpGroupResult
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.IconPicker
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpGroupCreateMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val createWarpGroup: CreateWarpGroup by inject()

    private var groupName = ""
    private var isConfirming = false

    override fun open() {
        val gui = AnvilGui(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_CREATE_TITLE))
        gui.setOnTopClick { it.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }
        gui.setOnNameInputChanged { newName ->
            if (!isConfirming) groupName = newName else isConfirming = false
        }

        val firstPane = StaticPane(1, 1)
        val bookItem = MenuIcons.item("java.anvil.group_name")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CREATE_NAME))
        firstPane.addItem(GuiItem(bookItem) { it.isCancelled = true }, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        // The middle slot takes an item to use as the group's icon, and also shows the "name taken" message.
        // Redrawing the anvil resets the text box to the first item's name, so keep that in step with what was typed.
        val iconPicker = IconPicker(player) {
            if (groupName.isNotEmpty()) bookItem.name(groupName)
            isConfirming = true
            gui.update()
        }
        gui.secondItemComponent.addPane(Slot.fromXY(0, 0), iconPicker.pane)

        val thirdPane = StaticPane(1, 1)
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME),
                PrimaryColourPalette.SUCCESS.color!!
            )
        val confirmGuiItem = GuiItem(confirmItem) {
            val chosenIcon = iconPicker.selected
            when (createWarpGroup.execute(player.uniqueId, groupName, chosenIcon?.type?.name, chosenIcon?.toIconMeta() ?: IconMeta())) {
                CreateWarpGroupResult.SUCCESS -> menuNavigator.goBack()
                CreateWarpGroupResult.NAME_BLANK -> menuNavigator.goBack()
                CreateWarpGroupResult.NAME_TAKEN -> iconPicker.showNotice(
                    MenuIcons.item("generic.error").name(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_RENAME_NAME_TAKEN),
                        PrimaryColourPalette.FAILED.color!!
                    )
                )
            }
        }
        thirdPane.addItem(confirmGuiItem, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0, 0), thirdPane)
        gui.show(player)
    }
}
