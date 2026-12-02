package dev.mizarc.waystonewarps.interaction.menus.use

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.HopperGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.discovery.IsPlayerFavouriteWarp
import dev.mizarc.waystonewarps.application.actions.discovery.RevokeDiscovery
import dev.mizarc.waystonewarps.application.actions.discovery.ToggleFavouriteDiscovery
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.infrastructure.mappers.toLocation
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpOptionsMenu
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.bindHeldCompass
import dev.mizarc.waystonewarps.interaction.utils.compassHand
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpOptionsMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
): Menu, KoinComponent {
    private val revokeDiscovery: RevokeDiscovery by inject()
    private val isPlayerFavouriteWarp: IsPlayerFavouriteWarp by inject()
    private val toggleFavouriteDiscovery: ToggleFavouriteDiscovery by inject()

    // Bedrock players get a native form instead of the inventory menu
    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) {
            BedrockWarpOptionsMenu(player, menuNavigator, warp, localizationProvider)
        } else {
            null
        }
    }

    override fun open() {
        bedrockMenu?.let {
            it.open()
            return
        }

        // Create menu
        val gui = HopperGui(localizationProvider.get(
            player.uniqueId,
            LocalizationKeys.MENU_WARP_OPTIONS_TITLE,
            warp.name
        ))
        val pane = StaticPane(5, 1)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }
        gui.slotsComponent.addPane(Slot.fromXY(0, 0), pane)

        // Add back menu item
        val backItem = MenuIcons.item("generic.back").name(
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!
        )
        val guiBackItem = GuiItem(backItem) { guiEvent ->
            menuNavigator.goBack()
        }
        pane.addItem(guiBackItem, 0, 0)


        // Add point menu item
        val guiPointItem: GuiItem
        if (player.compassHand() != null) {
            val pointItem = MenuIcons.item("user.options.bind_compass")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_BIND_COMPASS_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_BIND_COMPASS_LORE))
            guiPointItem = GuiItem(pointItem) { guiEvent ->
                bindCompass()
            }
            pane.addItem(guiPointItem, 2, 0)
        }
        else {
            val pointItem = MenuIcons.item("user.options.no_compass")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_NO_COMPASS_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_NO_COMPASS_LORE))
            guiPointItem = GuiItem(pointItem)
            pane.addItem(guiPointItem, 2, 0)
        }

        // Add favourite menu item
        val favouriteItem = if (isPlayerFavouriteWarp.execute(player.uniqueId, warp.id)) {
            MenuIcons.item("user.options.unfavourite")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_UNFAVOURITE_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_UNFAVOURITE_LORE))
        } else {
            MenuIcons.item("user.options.favourite")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_FAVOURITE_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_FAVOURITE_LORE))
        }
        val guiFavouriteItem = GuiItem(favouriteItem) { guiEvent ->
            toggleFavouriteDiscovery.execute(player.uniqueId, warp.id)
            open()
        }
        pane.addItem(guiFavouriteItem, 3, 0)

        // Add delete menu item
        val guiDeleteItem: GuiItem
        if (warp.playerId == player.uniqueId) {
            val deleteItem = MenuIcons.item("user.options.cannot_remove")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_CANNOT_DELETE_NAME), PrimaryColourPalette.UNAVAILABLE.color!!)
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_CANNOT_DELETE_LORE))
            guiDeleteItem = GuiItem(deleteItem)
        } else {
            val deleteItem = MenuIcons.item("user.options.remove")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_DELETE_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_OPTIONS_ITEM_DELETE_LORE))
            guiDeleteItem = GuiItem(deleteItem) { guiEvent ->
                val confirmMessage = localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.MENU_WARP_OPTIONS_CONFIRM_DELETE,
                    warp.name
                )
                menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, confirmMessage) {
                    revokeDiscovery.execute(player.uniqueId, warp.id)
                    menuNavigator.goBack()
                })
            }
        }
        pane.addItem(guiDeleteItem, 4, 0)

        gui.show(player)
    }

    private fun bindCompass() {
        val world = Bukkit.getWorld(warp.worldId) ?: return
        player.bindHeldCompass(warp.position.toLocation(world))
    }
}
