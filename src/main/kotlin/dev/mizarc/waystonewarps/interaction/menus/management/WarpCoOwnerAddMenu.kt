package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.createHead
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType

/**
 * Lets the owner pick a new co-owner from the players who have already discovered the waystone, so a co-owner
 * is always someone who made the trip there themselves.
 */
class WarpCoOwnerAddMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider,
    private val editor: CoOwnerEditor
) : Menu {
    private var page = 1

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        val candidates = editor.eligiblePlayers()
        val totalPages = ((candidates.size + HEADS_PER_PAGE - 1) / HEADS_PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)

        val gui = ChestGui(6, text(LocalizationKeys.MENU_WARP_COOWNER_ADD_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Border
        val borderPane = OutlinePane(9, 5)
        borderPane.applyMask(Mask(
            "111111111",
            "100000001",
            "100000001",
            "100000001",
            "111111111"
        ))
        borderPane.addItem(GuiItem(MenuIcons.item("generic.border").name(" ")) { it.isCancelled = true })
        borderPane.setRepeat(true)
        gui.addPane(Slot.fromXY(0, 1), borderPane)

        // Top row: back on the left, page controls on the right
        val controlsPane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        if (totalPages > 1) {
            val pageItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME, page.toString(), totalPages.toString()),
                    PrimaryColourPalette.INFO.color!!)
            controlsPane.addItem(GuiItem(pageItem), 7, 0)

            val prevItem = MenuIcons.item(if (page > 1) "generic.prev" else "generic.prev_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME),
                    if (page > 1) PrimaryColourPalette.INFO.color!! else PrimaryColourPalette.UNAVAILABLE.color!!)
            controlsPane.addItem(GuiItem(prevItem) {
                if (page > 1) {
                    page--
                    open()
                }
            }, 6, 0)

            val nextItem = MenuIcons.item(if (page < totalPages) "generic.next" else "generic.next_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME),
                    if (page < totalPages) PrimaryColourPalette.INFO.color!! else PrimaryColourPalette.UNAVAILABLE.color!!)
            controlsPane.addItem(GuiItem(nextItem) {
                if (page < totalPages) {
                    page++
                    open()
                }
            }, 8, 0)
        }

        // The heads of everyone who could be chosen
        val headPane = OutlinePane(7, 3)
        if (candidates.isEmpty()) {
            // The explanation is long, so the first line is the title and the rest is lore
            val emptyLines = wrapText(text(LocalizationKeys.MENU_WARP_COOWNER_ADD_EMPTY), 32)
            val emptyItem = MenuIcons.item("generic.info")
                .name(emptyLines.firstOrNull() ?: "", PrimaryColourPalette.INFO.color!!)
                .lore(emptyLines.drop(1))
            headPane.addItem(GuiItem(emptyItem) { it.isCancelled = true })
        }
        for (candidate in candidates.drop((page - 1) * HEADS_PER_PAGE).take(HEADS_PER_PAGE)) {
            val headItem = createHead(candidate)
                .name(candidate.name ?: "?")
                .lore(wrapText(text(LocalizationKeys.MENU_WARP_COOWNER_ADD_ITEM_LORE), 32))
            headPane.addItem(GuiItem(headItem) {
                editor.add(candidate)
                menuNavigator.goBack()
            })
        }
        gui.addPane(Slot.fromXY(1, 2), headPane)

        gui.show(player)
    }

    private companion object {
        const val HEADS_PER_PAGE = 21
    }
}
