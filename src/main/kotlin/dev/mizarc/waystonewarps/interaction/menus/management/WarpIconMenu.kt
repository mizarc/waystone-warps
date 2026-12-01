package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.FurnaceGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpIcon
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.concurrent.thread

class WarpIconMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator, 
    private val warp: Warp
): Menu, KoinComponent {
    private val updateWarpIcon: UpdateWarpIcon by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val localizationProvider: LocalizationProvider by inject()

    @Suppress("UnstableApiUsage")
    override fun open() {
        // Check if the player has permission to change the icon
        val canChangeIcon = PermissionHelper.canChangeIcon(player, warp.playerId, listCoOwners.execute(warp.id))
        if (!canChangeIcon) {
            menuNavigator.goBack()
            return
        }

        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        val title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ICON_TITLE)
        val gui = FurnaceGui(title)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }

        val fuelPane = StaticPane(1, 1)

        // Add info paper menu item
        val paperItem = ItemStack(Material.PAPER)
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ICON_INFO_ITEM_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ICON_INFO_ITEM_LORE))
        val guiIconEditorItem = GuiItem(paperItem) { guiEvent -> guiEvent.isCancelled = true }
        fuelPane.addItem(guiIconEditorItem, 0, 0)
        gui.fuelComponent.addPane(Slot.fromXY(0, 0), fuelPane)

        // Allow item to be placed in the slot
        val inputPane = StaticPane(1, 1)
        inputPane.setOnClick {guiEvent ->
            guiEvent.isCancelled = true
            val itemOnCursor = guiEvent.cursor

            if (itemOnCursor.type == Material.AIR) {
                inputPane.removeItem(0, 0)
                gui.update()
                return@setOnClick
            }

            inputPane.addItem(GuiItem(ItemStack(itemOnCursor.clone())), 0, 0)
            gui.update()
            thread(start = true) {
                Thread.sleep(1)
                player.setItemOnCursor(itemOnCursor)
            }
        }
        gui.ingredientComponent.addPane(Slot.fromXY(0, 0), inputPane)

        // Add confirm menu item
        val outputPane = StaticPane(1, 1)
        val confirmItem = ItemStack(Material.NETHER_STAR)
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME),
                PrimaryColourPalette.SUCCESS.color!!)
        val confirmGuiItem = GuiItem(confirmItem) { guiEvent ->
            guiEvent.isCancelled = true
            val newIcon = inputPane.getItem(Slot.fromXY(0, 0))?.item

            // Set icon if the item in slot
            if (newIcon != null) {
                val iconMeta = newIcon.toIconMeta()

                val result = updateWarpIcon.execute(
                    editorPlayerId = player.uniqueId,
                    warpId = warp.id,
                    materialName = newIcon.type.name,
                    iconMeta = iconMeta,
                    bypassOwnership = player.hasPermission("waystonewarps.bypass.icon"),
                )
            }

            // Go back to edit menu
            menuNavigator.goBack()
        }
        outputPane.addItem(confirmGuiItem, 0, 0)
        gui.outputComponent.addPane(Slot.fromXY(0, 0), outputPane)
        gui.show(player)
    }

    /**
     * Bedrock players can't drag an item into a slot, so they hold the item they want and tap a button instead.
     */
    private fun openBedrockForm() {
        val buttons = listOf(
            BedrockForms.Button(
                localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_ICON_USE_HELD),
                BedrockForms.Icons.WAYSTONE
            ) {
                val heldItem = player.inventory.itemInMainHand
                if (heldItem.type == Material.AIR) {
                    player.sendActionBar(Component.text(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_ICON_EMPTY_HAND)
                    ).color(PrimaryColourPalette.FAILED.color))
                    openBedrockForm()
                } else {
                    updateWarpIcon.execute(
                        editorPlayerId = player.uniqueId,
                        warpId = warp.id,
                        materialName = heldItem.type.name,
                        iconMeta = heldItem.toIconMeta(),
                        bypassOwnership = player.hasPermission("waystonewarps.bypass.icon"),
                    )
                    menuNavigator.goBack()
                }
            },
            BedrockForms.Button(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME),
                BedrockForms.Icons.BACK
            ) { menuNavigator.goBack() }
        )

        BedrockForms.menu(
            player,
            localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ICON_TITLE),
            localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_ICON_INSTRUCTIONS),
            buttons
        )
    }
}
