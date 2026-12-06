package dev.mizarc.waystonewarps.interaction.menus.admin

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.OutlinePane
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Mask
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.administration.FindDeletedWarps
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The trash as a menu (the same list as `/ww waystones trash`): deleted waystones, newest first, 21 to a page. Clicking
 * one puts it back with [AdminWaystoneOps.restore]; when something is built where it stood, an extra "restore anyway?"
 * confirmation follows. Needs the restore node, which is checked when the menu opens and again on every click.
 */
class AdminTrashMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val ops = AdminWaystoneOps()
    private val findDeletedWarps: FindDeletedWarps by inject()
    private var page = 1

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    private fun deniedMessage() = player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")

    override fun open() {
        if (!player.hasPermission(RESTORE_PERMISSION)) {
            deniedMessage()
            menuNavigator.goBack()
            return
        }
        val entries = findDeletedWarps.all()
        if (BedrockSupport.isBedrock(player)) {
            openBedrock(entries)
            return
        }
        val totalPages = ((entries.size + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)

        val gui = ChestGui(6, text(LocalizationKeys.MENU_ADMIN_TRASH_TITLE))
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

        val infoItem = MenuIcons.item("generic.info")
            .name(text(LocalizationKeys.MENU_ADMIN_TRASH_INFO_NAME, entries.size.toString()), PrimaryColourPalette.INFO.color!!)
            .lore(text(LocalizationKeys.MENU_ADMIN_TRASH_INFO_LORE))
        controlsPane.addItem(GuiItem(infoItem) { it.isCancelled = true }, 4, 0)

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
                .name(text(LocalizationKeys.MENU_ADMIN_TRASH_EMPTY), PrimaryColourPalette.INFO.color!!)
            listPane.addItem(GuiItem(emptyItem) { it.isCancelled = true })
        }
        for (entry in entries.drop((page - 1) * PER_PAGE).take(PER_PAGE)) {
            val warp = entry.warp
            val lines = detailLines(entry) + text(LocalizationKeys.MENU_ADMIN_TRASH_ITEM_CLICK)
            val item = ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta)
                .name(WarpNames.plain(warp.name))
                .lore(lines)
            listPane.addItem(GuiItem(item) { restore(entry) })
        }
        gui.addPane(Slot.fromXY(1, 2), listPane)
        gui.show(player)
    }

    private fun openBedrock(entries: List<DeletedWarp>) {
        val totalPages = ((entries.size + BEDROCK_PER_PAGE - 1) / BEDROCK_PER_PAGE).coerceAtLeast(1)
        page = page.coerceIn(1, totalPages)
        val buttons = mutableListOf<BedrockForms.Button>()
        for (entry in entries.drop((page - 1) * BEDROCK_PER_PAGE).take(BEDROCK_PER_PAGE)) {
            val label = "${WarpNames.forBedrock(entry.warp.name)}\n${ops.ownerName(entry.warp.playerId)} - ${stamp.format(entry.deletedAt)}"
            buttons.add(BedrockForms.Button(label, entry.warp.iconTexture()) { restore(entry) })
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
        val header = text(LocalizationKeys.MENU_ADMIN_TRASH_INFO_NAME, entries.size.toString()) +
            if (entries.isEmpty()) "\n" + text(LocalizationKeys.MENU_ADMIN_TRASH_EMPTY) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_ADMIN_TRASH_TITLE), header, buttons)
    }

    private fun detailLines(entry: DeletedWarp): List<String> {
        val warp = entry.warp
        val server = text(LocalizationKeys.COMMAND_WAYSTONES_TRASH_SERVER)
        return listOf(
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_ID, warp.id.toString().take(8)),
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_OWNER, ops.ownerName(warp.playerId)),
            text(LocalizationKeys.MENU_ADMIN_WAYSTONES_ITEM_LOCATION, ops.worldName(warp),
                warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString()),
            text(LocalizationKeys.MENU_ADMIN_TRASH_ITEM_DELETED, stamp.format(entry.deletedAt),
                entry.deletedBy?.let { ops.ownerName(it) } ?: server),
            text(LocalizationKeys.MENU_ADMIN_TRASH_ITEM_REASON, text(reasonKey(entry.reason)))
        )
    }

    private fun reasonKey(reason: DeleteReason): String = when (reason) {
        DeleteReason.PLAYER_BREAK -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_PLAYER_BREAK
        DeleteReason.ADMIN_DELETE -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_ADMIN_DELETE
        DeleteReason.INACTIVE -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_INACTIVE
    }

    /** Restores [entry]; a build in the way leads to a "restore anyway?" question instead of a refusal. */
    private fun restore(entry: DeletedWarp) {
        if (!player.hasPermission(RESTORE_PERMISSION)) {
            deniedMessage()
            return
        }
        val label = entry.id.toString().take(8)
        ops.restore(player, entry.id, label, force = false,
            onOccupied = { block -> askToForce(entry, label, block) },
            afterwards = { open() })
    }

    private fun askToForce(entry: DeletedWarp, label: String, block: String) {
        val title = text(LocalizationKeys.MENU_ADMIN_TRASH_CONFIRM_FORCE, WarpNames.plain(entry.warp.name), block)
        // The confirmation steps back to this menu by itself, so nothing reopens it here
        menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, title) {
            if (player.hasPermission(RESTORE_PERMISSION)) ops.restore(player, entry.id, label, force = true)
        })
    }

    private companion object {
        const val PER_PAGE = 21
        const val BEDROCK_PER_PAGE = 30
        const val RESTORE_PERMISSION = "waystonewarps.admin.waystones.restore"
        val stamp: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
    }
}
