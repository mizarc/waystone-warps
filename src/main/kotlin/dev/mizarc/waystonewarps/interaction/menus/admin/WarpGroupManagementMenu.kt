package dev.mizarc.waystonewarps.interaction.menus.admin

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.PaginatedPane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.groups.DeleteWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpGroupManagementMenu
import dev.mizarc.waystonewarps.interaction.utils.iconItem
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpGroupManagementMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val deleteWarpGroup: DeleteWarpGroup by inject()
    private val warpRepository: WarpRepository by inject()

    private var page = 1

    // Bedrock players get a native form instead of the inventory menu
    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) {
            BedrockWarpGroupManagementMenu(player, menuNavigator, localizationProvider)
        } else {
            null
        }
    }

    override fun open() {
        bedrockMenu?.let {
            it.open()
            return
        }

        val gui =
            ChestGui(6, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_TITLE))
        gui.setOnTopClick { it.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        // Border
        val outlinePane = OutlinePane(9, 5)
        val dividerItem = MenuIcons.item("generic.border").name(" ")
        outlinePane.applyMask(
            Mask(
                "111111111",
                "100000001",
                "100000001",
                "100000001",
                "111111111"
            )
        )
        outlinePane.addItem(GuiItem(dividerItem) { it.isCancelled = true })
        outlinePane.setRepeat(true)
        gui.addPane(Slot.fromXY(0, 1), outlinePane)

        val controlsPane = StaticPane(6, 1)

        // Back button
        val backItem = MenuIcons.item("generic.back")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME),
                PrimaryColourPalette.CANCELLED.color!!
            )
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        // Create group button
        val createItem = MenuIcons.item("admin.groups.create")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CREATE_NAME),
                PrimaryColourPalette.SUCCESS.color!!
            )
            .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CREATE_LORE))
        controlsPane.addItem(GuiItem(createItem) {
            menuNavigator.openMenu(WarpGroupCreateMenu(player, menuNavigator, localizationProvider))
        }, 1, 0)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        val groups = getAllWarpGroups.execute()

        // Build paginated group list
        val groupPane = PaginatedPane(7, 3)
        var currentPagePane = OutlinePane(7, 3)
        var counter = 0

        for (group in groups) {
            val warpCount = warpRepository.getAll().count { it.groupId == group.id }
            val groupItem = group.iconItem()
                .name(group.name)
                .lore(
                    localizationProvider.get(
                        player.uniqueId,
                        LocalizationKeys.MENU_WARP_GROUPS_ITEM_WARP_COUNT,
                        warpCount.toString()
                    ),
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_ITEM_ACTIONS)
                )
            currentPagePane.addItem(GuiItem(groupItem) { guiEvent ->
                if (guiEvent.isShiftClick) {
                    menuNavigator.openMenu(WarpGroupIconMenu(player, menuNavigator, group, localizationProvider))
                } else if (guiEvent.isRightClick) {
                    val confirmMsg = localizationProvider.get(
                        player.uniqueId,
                        LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CONFIRM_DELETE,
                        group.name,
                        warpCount.toString()
                    )
                    menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, confirmMsg) {
                        deleteWarpGroup.execute(group.id)
                        menuNavigator.goBack()
                        open()
                    })
                } else {
                    menuNavigator.openMenu(WarpGroupRenameMenu(player, menuNavigator, group, localizationProvider))
                }
            })
            counter++
            if (counter >= 21) {
                groupPane.addPage(Slot.fromXY(0, 0), currentPagePane)
                currentPagePane = OutlinePane(7, 3)
                counter = 0
            }
        }
        if (counter > 0) groupPane.addPage(Slot.fromXY(0, 0), currentPagePane)
        if (groups.isEmpty()) groupPane.addPage(Slot.fromXY(0, 0), OutlinePane(7, 3))
        gui.addPane(Slot.fromXY(1, 2), groupPane)

        addPaginator(gui, groupPane.pages.coerceAtLeast(1), page) { newPage ->
            page = newPage
            groupPane.page = page - 1
        }

        gui.show(player)
    }

    private fun addPaginator(gui: ChestGui, totalPages: Int, page: Int, updateContent: (Int) -> Unit) {
        var currentPage = page
        val paginatorPane = StaticPane(3, 1)

        fun updatePaginator() {
            paginatorPane.clear()
            val pageItem = MenuIcons.item("generic.page")
                .name(
                    localizationProvider.get(
                        player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME,
                        currentPage.toString(), totalPages.toString()
                    ), PrimaryColourPalette.INFO.color!!
                )
            paginatorPane.addItem(GuiItem(pageItem), 1, 0)

            if (currentPage <= 1) {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.prev_disabled")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME
                                ), PrimaryColourPalette.UNAVAILABLE.color!!
                            )
                    ), 0, 0
                )
            } else {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.prev")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME
                                )
                            )
                    ) {
                        currentPage--
                        updateContent(currentPage)
                        updatePaginator()
                        gui.update()
                    }, 0, 0
                )
            }

            if (currentPage >= totalPages) {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.next_disabled")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME
                                ), PrimaryColourPalette.UNAVAILABLE.color!!
                            )
                    ), 2, 0
                )
            } else {
                paginatorPane.addItem(
                    GuiItem(
                        MenuIcons.item("generic.next")
                            .name(
                                localizationProvider.get(
                                    player.uniqueId,
                                    LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME
                                )
                            )
                    ) {
                        currentPage++
                        updateContent(currentPage)
                        updatePaginator()
                        gui.update()
                    }, 2, 0
                )
            }
        }

        updatePaginator()
        gui.addPane(Slot.fromXY(6, 0), paginatorPane)
    }
}
