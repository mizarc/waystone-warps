package dev.mizarc.waystonewarps.interaction.menus.admin

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.infrastructure.services.InactiveCleanupRunner
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.Instant

/**
 * The inactive waystones as a menu (the same list as `/ww waystones inactive`): waystones whose owner and co-owners
 * have been away for some days. A button cycles the number of days (30, 60, 90, 180, 365; it starts at
 * `inactive_owner_days` when that is set). Clicking one opens [AdminWaystoneMenu]. The player data is read off the main
 * thread, so the list appears a moment after the menu was asked for.
 */
class AdminInactiveMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val ops = AdminWaystoneOps()
    private val findWarps: FindWarps by inject()
    private val runner: InactiveCleanupRunner by inject()
    private val config: ConfigService by inject()

    private var page = 1
    private var days = config.getInactiveOwnerDays().takeIf { it > 0 } ?: DEFAULT_DAYS
    private var found: List<InactiveWarps.Inactive>? = null
    private var foundFor = 0

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        if (!player.hasPermission(LIST_PERMISSION)) {
            player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }
        val cached = found
        if (cached != null && foundFor == days) {
            show(cached.filter { findWarps.byId(it.warp.id) != null })
            return
        }
        player.sendMessage("§e${text(LocalizationKeys.MENU_ADMIN_INACTIVE_SEARCHING, days.toString())}")
        val asked = days
        runner.scan(asked) { result ->
            ops.onSenderThread(player) {
                // Another day count was chosen in the meantime: that scan will report instead
                if (asked != days) return@onSenderThread
                found = result
                foundFor = asked
                if (player.isOnline) show(result)
            }
        }
    }

    private fun nextDays(): Int = DAY_STEPS.firstOrNull { it > days } ?: DAY_STEPS.first()

    private fun lines(item: InactiveWarps.Inactive): List<String> {
        val warp = item.warp
        return listOf(
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_ID, warp.id.toString().take(8)),
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_OWNER, ops.ownerName(warp.playerId)),
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_LOCATION, ops.worldName(warp),
                warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString()),
            text(LocalizationKeys.MENU_ADMIN_INACTIVE_ITEM_QUIET, InactiveWarps.daysAgo(item.lastActivity, Instant.now()).toString())
        )
    }

    private fun changeDays() {
        days = nextDays()
        page = 1
        found = null
        open()
    }

    private fun show(entries: List<InactiveWarps.Inactive>) {
        if (BedrockSupport.isBedrock(player)) {
            showBedrock(entries)
            return
        }
        val totalPages = ((entries.size + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)

        val gui = ChestGui(6, text(LocalizationKeys.MENU_ADMIN_INACTIVE_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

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

        val controlsPane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), controlsPane)
        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        controlsPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        val daysItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_ADMIN_INACTIVE_DAYS_NAME, days.toString()), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_INACTIVE_DAYS_LORE, nextDays().toString()))
        controlsPane.addItem(GuiItem(daysItem) { changeDays() }, 3, 0)

        val actionItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_ADMIN_INACTIVE_ACTION_NAME, config.getInactiveOwnerAction().name), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_INACTIVE_ACTION_LORE))
        controlsPane.addItem(GuiItem(actionItem) { it.isCancelled = true }, 4, 0)

        if (totalPages > 1) {
            val pageItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PAGE_NAME, page.toString(), totalPages.toString()),
                    PrimaryColourPalette.INFO.color!!)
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

        val listPane = OutlinePane(7, 3)
        if (entries.isEmpty()) {
            val emptyItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_NONE), PrimaryColourPalette.INFO.color!!)
            listPane.addItem(GuiItem(emptyItem) { it.isCancelled = true })
        }
        for (item in entries.drop((page - 1) * PER_PAGE).take(PER_PAGE)) {
            val warp = item.warp
            val icon = ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta)
                .name(WarpNames.plain(warp.name))
                .lore(lines(item) + text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_CLICK))
            listPane.addItem(GuiItem(icon) {
                menuNavigator.openMenu(AdminWaystoneMenu(player, menuNavigator, localizationProvider, warp))
            })
        }
        gui.addPane(Slot.fromXY(1, 2), listPane)
        gui.show(player)
    }

    private fun showBedrock(entries: List<InactiveWarps.Inactive>) {
        val totalPages = ((entries.size + BEDROCK_PER_PAGE - 1) / BEDROCK_PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)
        val buttons = mutableListOf<BedrockForms.Button>()
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_ADMIN_INACTIVE_DAYS_NAME, days.toString()), MenuIcons.texture("generic.info")) {
            changeDays()
        })
        for (item in entries.drop((page - 1) * BEDROCK_PER_PAGE).take(BEDROCK_PER_PAGE)) {
            val warp = item.warp
            val label = "${WarpNames.forBedrock(warp.name)}\n${ops.ownerName(warp.playerId)} - " +
                text(LocalizationKeys.MENU_ADMIN_INACTIVE_ITEM_QUIET, InactiveWarps.daysAgo(item.lastActivity, Instant.now()).toString())
            buttons.add(BedrockForms.Button(label, warp.iconTexture()) {
                menuNavigator.openMenu(AdminWaystoneMenu(player, menuNavigator, localizationProvider, warp))
            })
        }
        if (page > 1) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME), MenuIcons.texture("generic.prev")) {
                page--
                open()
            })
        }
        if (page < totalPages) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME), MenuIcons.texture("generic.next")) {
                page++
                open()
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })
        val header = text(LocalizationKeys.MENU_ADMIN_INACTIVE_ACTION_NAME, config.getInactiveOwnerAction().name) +
            if (entries.isEmpty()) "\n" + text(LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_NONE) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_ADMIN_INACTIVE_TITLE), header, buttons)
    }

    private companion object {
        const val PER_PAGE = 21
        const val BEDROCK_PER_PAGE = 30
        const val DEFAULT_DAYS = 90
        val DAY_STEPS = listOf(30, 60, 90, 180, 365)
        const val LIST_PERMISSION = "waystonewarps.admin.waystones.list"
    }
}
