package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.cost.SkinCosts
import dev.mizarc.waystonewarps.application.actions.management.GetAllWarpSkins
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpSkin
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.skins.SkinMenuLayout
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.skins.SkinPreview
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.CostText
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.SkinIcons
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Lets the owner pick a skin. With more than one enabled pack this first shows the packs, and a pack opens its skin
 * list (the same class, with [packId] set). With exactly one pack the skin list is shown straight away.
 * Clicking a skin applies it, charging its cost and refunding the previous skin (see UpdateWarpSkin).
 */
class WarpSkinsMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val warp: Warp,
    private val packId: String? = null
): Menu, KoinComponent {
    private val getAllWarpSkins: GetAllWarpSkins by inject()
    private val updateWarpSkin: UpdateWarpSkin by inject()
    private val paymentService: PaymentService by inject()

    private var page = 0

    private fun text(key: String, vararg args: Any) = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        val catalog = getAllWarpSkins.execute()
        val pack = packId?.let { id -> catalog.packs.firstOrNull { it.id == id } }
            ?: catalog.packs.singleOrNull()
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm(catalog.packs, pack)
            return
        }
        if (pack != null) openSkinList(pack) else openPackList(catalog.packs)
    }

    // ---- Java menus --------------------------------------------------------------------------------------------

    private fun openPackList(packs: List<SkinPack>) {
        val entries = packs.map { pack ->
            val item = ItemStack(material(pack.icon, Material.LODESTONE))
                .name(WarpNames.fromTyped(pack.displayName), NamedTextColor.WHITE)
            if (pack.description.isNotBlank()) item.lore(WarpNames.fromTyped(pack.description))
            GuiItem(item) { menuNavigator.openMenu(WarpSkinsMenu(player, menuNavigator, localizationProvider, warp, pack.id)) }
        }
        showGrid(text(LocalizationKeys.MENU_WARP_SKINS_PACKS_TITLE), entries)
    }

    private fun openSkinList(pack: SkinPack) {
        val creative = player.gameMode == GameMode.CREATIVE
        val entries = pack.skins.map { skin ->
            val item = ItemStack(material(skin.icon, Material.SMOOTH_STONE)).name(SkinIcons.displayName(skin), NamedTextColor.WHITE)
            if (skin.key == warp.block) {
                item.lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_CURRENT_LORE), PrimaryColourPalette.INFO.color)
            } else {
                val described = if (creative) CostText.describeSkin(SkinCost.FREE, player.uniqueId, localizationProvider, paymentService)
                    else CostText.describeSkin(skin.cost, player.uniqueId, localizationProvider, paymentService)
                val color = if (creative || canAfford(skin)) NamedTextColor.GRAY else NamedTextColor.RED
                item.lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_COST_LORE, described), color)
            }
            GuiItem(item) { guiEvent -> onSkinClick(skin, guiEvent.click.isRightClick) }
        }
        showGrid(text(LocalizationKeys.MENU_WARP_SKINS_TITLE), entries)
    }

    /** Right-click previews a skin. Left-click applies it, after a confirmation if it costs something. */
    private fun onSkinClick(skin: Skin, rightClick: Boolean) {
        val creative = player.gameMode == GameMode.CREATIVE
        if (rightClick) {
            menuNavigator.openMenu(WarpSkinPreviewMenu(player, menuNavigator, localizationProvider, skin, creative))
            return
        }
        if (skin.key == warp.block) return
        if (!SkinPreview.needsConfirmation(skin.cost, creative)) {
            apply(skin)
            return
        }
        if (!canAfford(skin)) {
            sendCannotAfford(skin.cost)
            return
        }
        val described = CostText.describeSkin(skin.cost, player.uniqueId, localizationProvider, paymentService)
        // The confirmation steps back to this menu afterwards, which redraws it, so apply() must not reopen it too
        menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, text(LocalizationKeys.MENU_WARP_SKINS_CONFIRM_TITLE, described)) {
            apply(skin, reopen = false)
        })
    }

    private fun canAfford(skin: Skin): Boolean {
        val price = SkinCosts.toPayment(skin.cost) ?: return true
        return if (skin.cost.type == SkinCostType.XP_POINTS) paymentService.canAffordXpPoints(player.uniqueId, price.wholeAmount)
            else paymentService.canAfford(player.uniqueId, price)
    }

    private fun sendCannotAfford(cost: SkinCost) {
        val described = CostText.describeSkin(cost, player.uniqueId, localizationProvider, paymentService)
        player.sendActionBar(Component.text(text(LocalizationKeys.FEEDBACK_WAYSTONE_SKIN_CANNOT_AFFORD, described))
            .color(NamedTextColor.RED))
    }

    private fun material(name: String, fallback: Material): Material = Material.matchMaterial(name) ?: fallback

    private fun apply(skin: Skin, reopen: Boolean = true) {
        val result = updateWarpSkin.execute(
            player.uniqueId, warp.id, skin.key, free = player.gameMode == GameMode.CREATIVE
        )
        when (result) {
            UpdateWarpSkinResult.Success -> {
                player.sendActionBar(Component.text(text(LocalizationKeys.FEEDBACK_WAYSTONE_SKIN_UPDATED))
                    .color(NamedTextColor.GREEN))
                if (reopen) BedrockForms.runSync(player) { open() }
            }
            is UpdateWarpSkinResult.CannotAfford -> sendCannotAfford(result.cost)
            UpdateWarpSkinResult.WarpNotFound -> {
                player.sendActionBar(Component.text(text(LocalizationKeys.FEEDBACK_WAYSTONE_INVALID)))
            }
            else -> {}
        }
    }

    /**
     * Draws [entries] in the shared layout: column 0 navigation, column 1 border, columns 2-8 seven entries per row,
     * as many rows as needed up to six, then pages of a full six rows.
     */
    private fun showGrid(title: String, entries: List<GuiItem>) {
        val rows = SkinMenuLayout.rows(entries.size)
        val pages = SkinMenuLayout.pageCount(entries.size)
        page = page.coerceIn(0, pages - 1)

        val gui = ChestGui(rows, title)
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val dividerPane = StaticPane(1, rows)
        val dividerItem = GuiItem(MenuIcons.item("generic.border").name(" ")) { guiEvent -> guiEvent.isCancelled = true }
        for (row in 0 until rows) dividerPane.addItem(dividerItem, 0, row)
        gui.addPane(Slot.fromXY(1, 0), dividerPane)

        val navigationPane = StaticPane(1, rows)
        gui.addPane(Slot.fromXY(0, 0), navigationPane)
        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color)
        navigationPane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        if (rows >= 2) {
            val tooltipItem = MenuIcons.item("generic.info")
                .name(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_NAME), PrimaryColourPalette.INFO.color)
                .lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_1))
                .lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_2))
                .lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_3))
                .lore(text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_4))
            navigationPane.addItem(GuiItem(tooltipItem) { guiEvent -> guiEvent.isCancelled = true }, 0, if (rows >= 3) 2 else 1)
        }

        val entryPane = StaticPane(SkinMenuLayout.ENTRY_COLUMNS, rows)
        gui.addPane(Slot.fromXY(SkinMenuLayout.FIRST_ENTRY_COLUMN, 0), entryPane)

        fun fill() {
            entryPane.clear()
            for ((slot, index) in SkinMenuLayout.entryRange(entries.size, page).withIndex()) {
                entryPane.addItem(entries[index], slot % SkinMenuLayout.ENTRY_COLUMNS, slot / SkinMenuLayout.ENTRY_COLUMNS)
            }
        }

        fun paginate() {
            // Arrows sit at the bottom of the navigation column: previous on row 5, next on row 6
            val prevRow = rows - 2
            val nextRow = rows - 1
            val prev = if (page > 0) GuiItem(MenuIcons.item("generic.prev").name(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME))) {
                page--; fill(); paginate(); gui.update()
            } else GuiItem(MenuIcons.item("generic.prev_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_PREV_NAME), PrimaryColourPalette.UNAVAILABLE.color))
            val next = if (page < pages - 1) GuiItem(MenuIcons.item("generic.next").name(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME))) {
                page++; fill(); paginate(); gui.update()
            } else GuiItem(MenuIcons.item("generic.next_disabled")
                .name(text(LocalizationKeys.MENU_COMMON_ITEM_NEXT_NAME), PrimaryColourPalette.UNAVAILABLE.color))
            navigationPane.addItem(prev, 0, prevRow)
            navigationPane.addItem(next, 0, nextRow)
        }

        fill()
        if (pages > 1) paginate()
        gui.show(player)
    }

    // ---- Bedrock (milestone 3 replaces this with the full form list) -------------------------------------------

    /** Bedrock players see the tooltip and the skins as text for now. */
    private fun openBedrockForm(packs: List<SkinPack>, pack: SkinPack?) {
        val names = (if (pack != null) listOf(pack) else packs).joinToString("\n") { p ->
            "${WarpNames.forBedrock(WarpNames.fromTyped(p.displayName))}\n" +
                p.skins.joinToString("\n") { "• ${WarpNames.forBedrock(SkinIcons.displayName(it))}" }
        }
        val content = listOf(
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_1),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_2),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_3),
            text(LocalizationKeys.MENU_WARP_SKINS_ITEM_TOOLTIP_LINE_4)
        ).joinToString("\n") + "\n\n" + names

        BedrockForms.menu(
            player,
            text(LocalizationKeys.MENU_WARP_SKINS_TITLE),
            content,
            listOf(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
                menuNavigator.goBack()
            })
        )
    }
}
