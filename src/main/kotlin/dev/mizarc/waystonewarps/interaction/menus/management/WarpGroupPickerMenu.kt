package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.PaginatedPane
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroup
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpGroupPickerMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val assignWarpGroup: AssignWarpGroup by inject()

    private var page = 1

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        val gui = ChestGui(4, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_PICKER_TITLE))
        gui.setOnTopClick { it.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val controlsPane = StaticPane(6, 1)

        // Back button
        val backItem = MenuIcons.item("generic.back")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME),
                PrimaryColourPalette.CANCELLED.color!!
            )
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        // No Group button
        val noGroupItem = MenuIcons.item("config.group_picker.none")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_NONE_NAME),
                PrimaryColourPalette.UNAVAILABLE.color!!
            )
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_NONE_LORE))
        controlsPane.addItem(GuiItem(noGroupItem) {
            assignWarpGroup.execute(
                editorPlayerId = player.uniqueId,
                warpId = warp.id,
                groupId = null,
                bypassOwnership = player.hasPermission("waystonewarps.bypass.rename")
            )
            menuNavigator.goBack()
        }, 1, 0)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        val groups = getAllWarpGroups.execute()

        // Build paginated group list (rows 1-3, full width, no border)
        val groupPane = PaginatedPane(9, 3)
        var currentPagePane = OutlinePane(9, 3)
        var counter = 0

        for (group in groups) {
            val isCurrent = warp.groupId == group.id
            val loreLine = if (isCurrent) {
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_CURRENT)
            } else {
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_CLICK)
            }
            val groupItem = MenuIcons.item(if (isCurrent) "config.group_picker.current" else "config.group_picker.other")
                .name(group.name)
                .lore(loreLine)
            currentPagePane.addItem(GuiItem(groupItem) {
                assignWarpGroup.execute(
                    editorPlayerId = player.uniqueId,
                    warpId = warp.id,
                    groupId = group.id,
                    bypassOwnership = player.hasPermission("waystonewarps.bypass.rename")
                )
                menuNavigator.goBack()
            })
            counter++
            if (counter >= 27) {
                groupPane.addPage(Slot.fromXY(0, 0), currentPagePane)
                currentPagePane = OutlinePane(9, 3)
                counter = 0
            }
        }
        if (counter > 0) groupPane.addPage(Slot.fromXY(0, 0), currentPagePane)
        if (groups.isEmpty()) groupPane.addPage(Slot.fromXY(0, 0), OutlinePane(9, 3))
        gui.addPane(Slot.fromXY(0, 1), groupPane)

        // Paginator
        val totalPages = groupPane.pages.coerceAtLeast(1)
        val paginatorPane = StaticPane(3, 1)

        fun updatePaginator() {
            paginatorPane.clear()
            val pageItem = MenuIcons.item("generic.page")
                .name(
                    localizationProvider.get(
                        player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME,
                        page.toString(), totalPages.toString()
                    ), PrimaryColourPalette.INFO.color!!
                )
            paginatorPane.addItem(GuiItem(pageItem), 1, 0)

            if (page > 1) {
                val prevItem = MenuIcons.item("generic.prev")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME))
                paginatorPane.addItem(GuiItem(prevItem) {
                    page--
                    groupPane.page = page - 1
                    updatePaginator()
                    gui.update()
                }, 0, 0)
            } else {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.prev_disabled")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME
                                ), PrimaryColourPalette.UNAVAILABLE.color
                            )
                    ), 0, 0
                )
            }

            if (page < totalPages) {
                val nextItem = MenuIcons.item("generic.next")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME))
                paginatorPane.addItem(GuiItem(nextItem) {
                    page++
                    groupPane.page = page - 1
                    updatePaginator()
                    gui.update()
                }, 2, 0)
            } else {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.next_disabled")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME
                                ), PrimaryColourPalette.UNAVAILABLE.color
                            )
                    ), 2, 0
                )
            }
        }

        updatePaginator()
        gui.addPane(Slot.fromXY(6, 0), paginatorPane)
        gui.show(player)
    }

    /** Bedrock players pick the group from a list of buttons. */
    private fun openBedrockForm() {
        fun text(key: String) = localizationProvider.get(player.uniqueId, key)

        fun assign(groupId: java.util.UUID?) {
            assignWarpGroup.execute(
                editorPlayerId = player.uniqueId,
                warpId = warp.id,
                groupId = groupId,
                bypassOwnership = player.hasPermission("waystonewarps.bypass.rename")
            )
            menuNavigator.goBack()
        }

        val buttons = mutableListOf<BedrockForms.Button>()
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_NONE_NAME), MenuIcons.texture("config.group_picker.none")) {
            assign(null)
        })
        for (group in getAllWarpGroups.execute()) {
            val isCurrent = warp.groupId == group.id
            val label = if (isCurrent) "${group.name}\n§8${text(LocalizationKeys.MENU_WARP_GROUP_PICKER_ITEM_CURRENT)}" else group.name
            buttons.add(BedrockForms.Button(label, group.iconTexture()) { assign(group.id) })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_GROUP_PICKER_TITLE), "", buttons)
    }
}
