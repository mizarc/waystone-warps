package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.cost.SkinCosts
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.domain.skins.CostSlot
import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinPreview
import dev.mizarc.waystonewarps.infrastructure.services.payment.CostItems
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.CostText
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.SkinIcons
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Shows what a skin is made of: its five blocks in structure order, with what it costs at the end of the row.
 * Nothing here can be clicked except the back button. [free] is true in creative mode, where nothing is charged.
 */
class WarpSkinPreviewMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider,
    private val skin: Skin,
    private val free: Boolean
): Menu, KoinComponent {
    private val paymentService: PaymentService by inject()

    private fun text(key: String, vararg args: Any) = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        val skinName = SkinIcons.displayName(skin)
        val gui = ChestGui(1, text(LocalizationKeys.MENU_WARP_SKINS_PREVIEW_TITLE, skinName))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val pane = StaticPane(9, 1)
        gui.addPane(Slot.fromXY(0, 0), pane)

        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        pane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, SkinPreview.BACK_COLUMN, 0)

        for (column in SkinPreview.BORDER_COLUMNS) pane.addItem(borderItem(), column, 0)

        for ((index, block) in skin.blocks.take(SkinPreview.BLOCK_COUNT).withIndex()) {
            val item = ItemStack(SkinIcons.blockMaterial(block)).name(BedrockForms.prettyName(block), NamedTextColor.WHITE)
            pane.addItem(GuiItem(item) { guiEvent -> guiEvent.isCancelled = true }, SkinPreview.blockColumn(index), 0)
        }

        pane.addItem(costItem(skinName) ?: borderItem(), SkinPreview.COST_COLUMN, 0)
        gui.show(player)
    }

    private fun borderItem() = GuiItem(MenuIcons.item("generic.border").name(" ")) { guiEvent -> guiEvent.isCancelled = true }

    /** The cost slot: the cost item, a paper describing the cost, or null when there is nothing to pay. */
    private fun costItem(skinName: String): GuiItem? {
        val price = (if (free) null else SkinCosts.toPayment(skin.cost)) ?: return null
        val maxStack = CostItems.material(price).maxStackSize
        val described = CostText.describeSkin(skin.cost, player.uniqueId, localizationProvider, paymentService)
        val costLine = text(LocalizationKeys.MENU_WARP_SKINS_ITEM_COST_LORE, described)
        val item = when (SkinPreview.costSlot(skin.cost, free, maxStack)) {
            CostSlot.NONE -> return null
            CostSlot.ITEM -> CostItems.create(price, price.wholeAmount).lore(costLine)
            CostSlot.PAPER -> MenuIcons.item("generic.page").name(skinName, NamedTextColor.WHITE).lore(costLine)
        }
        return GuiItem(item) { guiEvent -> guiEvent.isCancelled = true }
    }
}
