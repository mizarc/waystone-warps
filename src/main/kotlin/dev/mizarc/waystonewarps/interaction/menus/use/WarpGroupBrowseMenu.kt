package dev.mizarc.waystonewarps.interaction.menus.use

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.PaginatedPane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.discovery.GetPlayerWarpAccess
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockWarpFavouritesMenu
import dev.mizarc.waystonewarps.interaction.menus.admin.WarpGroupManagementMenu
import dev.mizarc.waystonewarps.interaction.utils.iconItem
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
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

class WarpGroupBrowseMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val getPlayerWarpAccess: GetPlayerWarpAccess by inject()

    private var page = 1

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        val gui = ChestGui(6, localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUPS_TITLE))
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

        // Back button
        val controlsPane = StaticPane(6, 1)
        val backItem = MenuIcons.item("generic.back")
            .name(
                localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME),
                PrimaryColourPalette.CANCELLED.color!!
            )
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        // Only admins (or anyone given the permission) can manage groups
        if (player.hasPermission("waystonewarps.admin.manage_groups")) {
            val manageGroupsItem = MenuIcons.item("user.browse.manage_groups")
                .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_ADMIN_BUTTON_NAME))
                .lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_ADMIN_BUTTON_LORE))
            controlsPane.addItem(GuiItem(manageGroupsItem) {
                menuNavigator.openMenu(WarpGroupManagementMenu(player, menuNavigator, localizationProvider))
            }, 1, 0)
        }
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        // Count accessible warps per group
        val accessibleWarps = getPlayerWarpAccess.execute(player.uniqueId)
        val warpCountByGroup = accessibleWarps
            .filter { it.groupId != null }
            .groupBy { it.groupId!! }
            .mapValues { it.value.size }

        val groups = getAllWarpGroups.execute()

        // Build paginated group list
        val groupPane = PaginatedPane(7, 3)
        var currentPagePane = OutlinePane(7, 3)
        var counter = 0

        for (group in groups) {
            val count = warpCountByGroup[group.id] ?: 0
            val groupItem = group.iconItem()
                .name(group.name)
                .lore(
                    localizationProvider.get(
                        player.uniqueId,
                        LocalizationKeys.MENU_WARP_GROUPS_ITEM_WARP_COUNT,
                        count.toString()
                    ),
                    localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_GROUPS_ITEM_CLICK_TO_BROWSE)
                )
            currentPagePane.addItem(GuiItem(groupItem) {
                menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider, group.id, group.name))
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

            val pageNumberItem = MenuIcons.item("generic.page")
                .name(
                    localizationProvider.get(
                        player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME,
                        currentPage.toString(), totalPages.toString()
                    ), PrimaryColourPalette.INFO.color!!
                )
            paginatorPane.addItem(GuiItem(pageNumberItem), 1, 0)

            if (currentPage <= 1) {
                val prevItem = MenuIcons.item("generic.prev_disabled")
                    .name(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME),
                        PrimaryColourPalette.UNAVAILABLE.color!!
                    )
                paginatorPane.addItem(GuiItem(prevItem), 0, 0)
            } else {
                val prevItem = MenuIcons.item("generic.prev")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME))
                paginatorPane.addItem(GuiItem(prevItem) {
                    currentPage--
                    updateContent(currentPage)
                    updatePaginator()
                    gui.update()
                }, 0, 0)
            }

            if (currentPage >= totalPages) {
                val nextItem = MenuIcons.item("generic.next_disabled")
                    .name(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME),
                        PrimaryColourPalette.UNAVAILABLE.color!!
                    )
                paginatorPane.addItem(GuiItem(nextItem), 2, 0)
            } else {
                val nextItem = MenuIcons.item("generic.next")
                    .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME))
                paginatorPane.addItem(GuiItem(nextItem) {
                    currentPage++
                    updateContent(currentPage)
                    updatePaginator()
                    gui.update()
                }, 2, 0)
            }
        }

        updatePaginator()
        gui.addPane(Slot.fromXY(6, 0), paginatorPane)
    }

    /** Bedrock players browse groups from a list of buttons. */
    private fun openBedrockForm() {
        fun text(key: String, vararg args: Any?) = localizationProvider.get(player.uniqueId, key, *args)

        val warpCountByGroup = getPlayerWarpAccess.execute(player.uniqueId)
            .filter { it.groupId != null }
            .groupBy { it.groupId!! }
            .mapValues { it.value.size }

        val buttons = mutableListOf<BedrockForms.Button>()

        // Bedrock has no right click, so favouriting is done from a list of its own
        buttons.add(BedrockForms.Button(text(LocalizationKeys.BEDROCK_FAVOURITES_BUTTON), MenuIcons.texture("bedrock.favourites_list")) {
            menuNavigator.openMenu(BedrockWarpFavouritesMenu(player, menuNavigator, localizationProvider))
        })
        if (player.hasPermission("waystonewarps.admin.manage_groups")) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_ADMIN_BUTTON_NAME), MenuIcons.texture("user.browse.manage_groups")) {
                menuNavigator.openMenu(WarpGroupManagementMenu(player, menuNavigator, localizationProvider))
            })
        }
        for (group in getAllWarpGroups.execute()) {
            val count = warpCountByGroup[group.id] ?: 0
            buttons.add(BedrockForms.Button(
                "${group.name}\n§8${text(LocalizationKeys.MENU_WARP_GROUPS_ITEM_WARP_COUNT, count.toString())}",
                group.iconTexture()
            ) {
                menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider, group.id, group.name))
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_GROUPS_TITLE), "", buttons)
    }
}
