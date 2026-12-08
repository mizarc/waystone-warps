package dev.mizarc.waystonewarps.interaction.menus.admin

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockAdminWaystonesMenu
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.PlayerSearchMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack

/**
 * An admin's list of every waystone on the server (opened with `/ww waystones menu`). Search by name, owner or the
 * start of an id, narrow it to this world or to what is near, and click one to teleport to it, give it to another
 * player or delete it ([AdminWaystoneMenu]).
 */
class AdminWaystonesMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu {
    private val ops = AdminWaystoneOps()
    private var page = 1
    private var scope = FindWarps.BrowseScope.ALL
    private var query = ""

    private val bedrockMenu by lazy {
        if (BedrockSupport.isBedrock(player)) BedrockAdminWaystonesMenu(player, menuNavigator, localizationProvider) else null
    }

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    /** Only a real String is a search; anything else (coming back from another menu) keeps the search as it was. */
    override fun passData(data: Any?) {
        if (data is String) {
            query = data.trim()
            page = 1
        }
    }

    override fun open() {
        if (!player.hasPermission(LIST_PERMISSION)) {
            player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }
        bedrockMenu?.let {
            it.open()
            return
        }

        val entries = ops.browse(player, query, scope)
        val totalPages = ((entries.size + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)

        val gui = ChestGui(6, text(LocalizationKeys.MENU_ADMIN_WAYSTONES_TITLE))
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
            "111111110"
        ))
        borderPane.addItem(GuiItem(MenuIcons.item("generic.border").name(" ")) { it.isCancelled = true })
        borderPane.setRepeat(true)
        gui.addPane(Slot.fromXY(0, 1), borderPane)

        // The status button sits in the bottom right corner, where the border has a gap for it
        val statusPane = StaticPane(1, 1)
        val statusItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_STATUS_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_STATUS_LORE))
        statusPane.addItem(GuiItem(statusItem) {
            menuNavigator.openMenu(AdminStatusMenu(player, menuNavigator, localizationProvider))
        }, 0, 0)
        gui.addPane(Slot.fromXY(8, 5), statusPane)

        // Controls: back, scope, search (and clear), page controls
        val controlsPane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)

        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        if (player.hasPermission(RESTORE_PERMISSION)) {
            val trashItem = MenuIcons.item("generic.no")
                .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_TRASH_NAME), PrimaryColourPalette.INFO.color!!)
                .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_TRASH_LORE))
            controlsPane.addItem(GuiItem(trashItem) {
                menuNavigator.openMenu(AdminTrashMenu(player, menuNavigator, localizationProvider))
            }, 1, 0)
        }

        val inactiveItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_INACTIVE_NAME), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_INACTIVE_LORE))
        controlsPane.addItem(GuiItem(inactiveItem) {
            menuNavigator.openMenu(AdminInactiveMenu(player, menuNavigator, localizationProvider))
        }, 5, 0)

        val scopeIcon = when (scope) {
            FindWarps.BrowseScope.ALL -> "user.browse.view_discovered"
            FindWarps.BrowseScope.THIS_WORLD -> "user.browse.view_owned"
            FindWarps.BrowseScope.NEAR -> "user.browse.sort_nearest"
        }
        val scopeItem = MenuIcons.item(scopeIcon)
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_NAME, scopeName(scope)), PrimaryColourPalette.INFO.color)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_LORE))
        controlsPane.addItem(GuiItem(scopeItem) {
            scope = FindWarps.BrowseScope.entries[(scope.ordinal + 1) % FindWarps.BrowseScope.entries.size]
            page = 1
            open()
        }, 2, 0)

        val searchItem = MenuIcons.item("generic.search")
            .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SEARCH_NAME), PrimaryColourPalette.INFO.color)
            .lore(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SEARCH_LORE))
        controlsPane.addItem(GuiItem(searchItem) { menuNavigator.openMenu(PlayerSearchMenu(player, menuNavigator)) }, 3, 0)

        if (query.isNotEmpty()) {
            val clearItem = MenuIcons.item("generic.clear_search")
                .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SEARCH_CLEAR, query), PrimaryColourPalette.CANCELLED.color)
            controlsPane.addItem(GuiItem(clearItem) {
                query = ""
                page = 1
                open()
            }, 4, 0)
        }

        if (totalPages > 1) {
            val pageItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME, page.toString(), totalPages.toString()),
                    PrimaryColourPalette.INFO.color)
            controlsPane.addItem(GuiItem(pageItem), 7, 0)

            val prevItem = MenuIcons.item(if (page > 1) "generic.prev" else "generic.prev_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME),
                    if (page > 1) PrimaryColourPalette.INFO.color else PrimaryColourPalette.UNAVAILABLE.color!!)
            controlsPane.addItem(GuiItem(prevItem) {
                if (page > 1) {
                    page--
                    open()
                }
            }, 6, 0)

            val nextItem = MenuIcons.item(if (page < totalPages) "generic.next" else "generic.next_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME),
                    if (page < totalPages) PrimaryColourPalette.INFO.color else PrimaryColourPalette.UNAVAILABLE.color!!)
            controlsPane.addItem(GuiItem(nextItem) {
                if (page < totalPages) {
                    page++
                    open()
                }
            }, 8, 0)
        }

        // The waystones on this page
        val listPane = OutlinePane(7, 3)
        if (entries.isEmpty()) {
            val emptyItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.MENU_ADMIN_WAYSTONES_EMPTY), PrimaryColourPalette.INFO.color)
            listPane.addItem(GuiItem(emptyItem) { it.isCancelled = true })
        }
        for (entry in entries.drop((page - 1) * PER_PAGE).take(PER_PAGE)) {
            val warp = entry.warp
            val lines = mutableListOf(
                text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_ID, warp.id.toString().take(8)),
                text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_OWNER, ops.ownerName(warp.playerId)),
                text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_LOCATION, ops.worldName(warp),
                    warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString())
            )
            entry.distance?.let { lines += text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_DISTANCE, it.toInt().toString()) }
            lines += text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_CLICK)
            val item = ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta)
                .name(WarpNames.plain(warp.name))
                .lore(lines)
            listPane.addItem(GuiItem(item) {
                menuNavigator.openMenu(AdminWaystoneMenu(player, menuNavigator, localizationProvider, warp))
            })
        }
        gui.addPane(Slot.fromXY(1, 2), listPane)

        gui.show(player)
    }

    private fun scopeName(scope: FindWarps.BrowseScope): String = when (scope) {
        FindWarps.BrowseScope.ALL -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_ALL)
        FindWarps.BrowseScope.THIS_WORLD -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_WORLD)
        FindWarps.BrowseScope.NEAR -> text(LocalizationKeys.MENU_ADMIN_WAYSTONES_SCOPE_NEAR, FindWarps.NEAR_RADIUS.toInt().toString())
    }

    private companion object {
        const val PER_PAGE = 21
        const val LIST_PERMISSION = "waystonewarps.admin.waystones.list"
        const val RESTORE_PERMISSION = "waystonewarps.admin.waystones.restore"
    }
}
