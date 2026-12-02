package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.ExtraWarpCostResult
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.infrastructure.services.payment.CostItems
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.CostText
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.wrapText
import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Tag
import org.bukkit.block.ShulkerBox
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.persistence.PersistentDataType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

/**
 * An anvil where a player pays an item cost, so they know exactly what they are handing over.
 *
 * The left slot shows what is owed. The middle slot is where the payment goes. Whatever the player puts there is moved
 * into this menu's keeping straight away, and counted. Costs bigger than one stack are paid with shulker boxes
 * holding the items, and more boxes can be added one at a time if one isn't enough.
 *
 * Nothing is taken until the player confirms. Closing the menu, for any reason, gives back everything exactly as it
 * was handed in. Once the waystone is placed the owed items are taken out and the rest, including the shulker
 * boxes, goes back to the player.
 *
 * @param onPaid Places the waystone. Called once the payment is complete, and returns whether it worked. When it does
 * it is expected to open whatever menu comes next.
 */
class ItemPaymentMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val cost: PaymentCost,
    private val onPaid: () -> Boolean
) : Menu, KoinComponent {
    private val localizationProvider: LocalizationProvider by inject()
    private val calculateExtraWarpCost: CalculateExtraWarpCost by inject()
    private val scheduler: SchedulerService by inject()

    private val required = cost.wholeAmount
    private val needsShulker = required > CostItems.material(cost).maxStackSize

    /** Everything the player has handed in, exactly as it was handed in. */
    private val held = mutableListOf<ItemStack>()
    private var finished = false
    private var task: Task? = null

    private val sessionKey = NamespacedKey("waystonewarps", "payment_display")
    private val session = UUID.randomUUID().toString()

    private fun text(key: String, vararg args: Any?) = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        val gui = AnvilGui(text(LocalizationKeys.MENU_ITEM_PAYMENT_TITLE))

        // Only the middle slot takes items. Double clicks would gather from the other slots, so they are blocked.
        gui.setOnTopClick { event ->
            if (event.rawSlot != 1 || event.click == ClickType.DOUBLE_CLICK) event.isCancelled = true
        }
        gui.setOnBottomClick { event -> if (event.click == ClickType.DOUBLE_CLICK) event.isCancelled = true }
        gui.setOnNameInputChanged { }
        gui.setOnClose { event ->
            // Anything still sitting in the middle slot goes back, then everything that was handed in
            val top = event.inventory
            top.getItem(1)?.takeIf { it.type != Material.AIR }?.let {
                giveBack(it)
                top.setItem(1, null)
            }
            task?.cancel()
            if (!finished) {
                finished = true
                held.forEach { giveBack(it) }
                held.clear()
            }
        }

        // What is owed, shown in the left slot
        val displayItem = createDisplayItem()
        val firstPane = StaticPane(1, 1)
        firstPane.addItem(GuiItem(displayItem) { event -> event.isCancelled = true }, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        // Confirm, in the result slot
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(text(LocalizationKeys.MENU_ITEM_PAYMENT_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!)
            .lore(wrapText(text(LocalizationKeys.MENU_ITEM_PAYMENT_CONFIRM_LORE), 40))
        val resultPane = StaticPane(1, 1)
        resultPane.addItem(GuiItem(confirmItem) { event ->
            event.isCancelled = true
            confirm()
        }, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0, 0), resultPane)

        this.gui = gui
        this.displayItem = displayItem
        gui.show(player)
        tick()
    }

    private var gui: AnvilGui? = null
    private var displayItem: ItemStack? = null

    /** The item in the left slot. Its name is the cost followed by the item, which also fills the rename box. */
    private fun createDisplayItem(): ItemStack {
        val material = CostItems.material(cost)
        val item = if (needsShulker) ItemStack(Material.SHULKER_BOX) else CostItems.create(cost, required)
        item.name(text(LocalizationKeys.MENU_ITEM_PAYMENT_COST_NAME, required, CostText.itemName(cost)), PrimaryColourPalette.INFO.color!!)
        updateDisplayLore(item)
        // Marks the item as this menu's, so it can never be mistaken for a real item
        item.editMeta { it.persistentDataContainer.set(sessionKey, PersistentDataType.STRING, session) }
        return item
    }

    private fun updateDisplayLore(item: ItemStack) {
        val lines = mutableListOf(text(LocalizationKeys.MENU_ITEM_PAYMENT_COST_PAID, paid(), required))
        lines.addAll(wrapText(text(LocalizationKeys.MENU_ITEM_PAYMENT_COST_PUT), 40))
        if (needsShulker) lines.addAll(wrapText(text(LocalizationKeys.MENU_ITEM_PAYMENT_COST_SHULKER), 40))
        item.lore(lines)
    }

    /** Checks the middle slot every few ticks, so however an item got there it is picked up. */
    private fun tick() {
        task = scheduler.scheduleForPlayer(player.uniqueId, 4) {
            if (finished) return@scheduleForPlayer
            collect()
            tick()
        }
    }

    /** Moves whatever is in the middle slot into the menu's keeping, or gives it back if it isn't payment. */
    private fun collect() {
        val top = player.openInventory.topInventory
        // Only act on this menu's anvil, found by the marker on the left slot's item
        val marker = top.getItem(0)?.itemMeta?.persistentDataContainer?.get(sessionKey, PersistentDataType.STRING)
        if (marker != session) return

        val stack = top.getItem(1)?.takeIf { it.type != Material.AIR } ?: return
        top.setItem(1, null)

        val rejection = rejectionFor(stack)
        if (rejection == null) {
            held.add(stack)
        } else {
            giveBack(stack)
            player.sendActionBar(Component.text(rejection).color(PrimaryColourPalette.FAILED.color))
        }

        // The slot is empty, so redrawing the anvil can't remove anything
        displayItem?.let { updateDisplayLore(it) }
        gui?.update()
    }

    /** Why this item can't be used as payment, or null if it can. */
    private fun rejectionFor(stack: ItemStack): String? {
        if (CostItems.matches(stack, cost)) {
            return if (needsShulker) text(LocalizationKeys.MENU_ITEM_PAYMENT_NEEDS_SHULKER) else null
        }
        if (isShulkerBox(stack)) {
            return if (countInside(stack) > 0) null else text(LocalizationKeys.MENU_ITEM_PAYMENT_EMPTY_SHULKER, CostText.itemName(cost))
        }
        return text(LocalizationKeys.MENU_ITEM_PAYMENT_INVALID)
    }

    private fun isShulkerBox(stack: ItemStack) = Tag.SHULKER_BOXES.isTagged(stack.type)

    private fun shulkerOf(stack: ItemStack): ShulkerBox? {
        val meta = stack.itemMeta as? BlockStateMeta ?: return null
        if (!meta.hasBlockState()) return null
        return meta.blockState as? ShulkerBox
    }

    private fun countInside(stack: ItemStack): Int {
        val box = shulkerOf(stack) ?: return 0
        return box.inventory.contents.filterNotNull().filter { CostItems.matches(it, cost) }.sumOf { it.amount }
    }

    private fun paid(): Int = held.sumOf { if (CostItems.matches(it, cost)) it.amount else countInside(it) }

    private fun confirm() {
        // Anything in the middle slot counts first
        collect()
        val paid = paid()
        if (paid < required) {
            player.sendActionBar(Component.text(text(LocalizationKeys.MENU_ITEM_PAYMENT_NOT_ENOUGH, required - paid))
                .color(PrimaryColourPalette.FAILED.color))
            return
        }

        // Another waystone may have been placed while paying, which changes the cost
        val fresh = (calculateExtraWarpCost.execute(player.uniqueId) as? ExtraWarpCostResult.Required)?.cost
        if (fresh != cost) {
            player.sendMessage(Component.text(text(LocalizationKeys.MENU_ITEM_PAYMENT_COST_CHANGED))
                .color(PrimaryColourPalette.FAILED.color))
            menuNavigator.goBack()
            return
        }

        // Work out what is left over after taking the cost, without touching what was handed in
        val leftovers = settle() ?: run {
            menuNavigator.goBack()
            return
        }

        // From here the menu no longer owns the items
        val originals = held.toList()
        finished = true
        held.clear()
        task?.cancel()

        // If placing the waystone blows up, the player gets everything back instead of losing it
        val placed = try {
            onPaid()
        } catch (e: Exception) {
            java.util.logging.Logger.getLogger("WaystoneWarps").log(java.util.logging.Level.SEVERE, "Placing a waystone after payment failed", e)
            false
        }

        if (placed) {
            leftovers.forEach { giveBack(it) }
        } else {
            originals.forEach { giveBack(it) }
            player.sendMessage(Component.text(text(LocalizationKeys.MENU_ITEM_PAYMENT_FAILED))
                .color(PrimaryColourPalette.FAILED.color))
            menuNavigator.goBack()
        }
    }

    /**
     * What goes back to the player once the cost has been taken from what they handed in: spare items, and shulker
     * boxes with the cost removed from them. Null if the cost couldn't be taken.
     */
    private fun settle(): List<ItemStack>? {
        var remaining = required
        val leftovers = mutableListOf<ItemStack>()
        for (original in held) {
            val item = original.clone()
            if (CostItems.matches(item, cost)) {
                val taken = minOf(item.amount, remaining)
                item.amount -= taken
                remaining -= taken
                if (item.amount > 0) leftovers.add(item)
                continue
            }

            val meta = item.itemMeta as? BlockStateMeta ?: return null
            val box = meta.blockState as? ShulkerBox ?: return null
            val contents = box.inventory
            for (slot in 0 until contents.size) {
                if (remaining <= 0) break
                val inner = contents.getItem(slot) ?: continue
                if (!CostItems.matches(inner, cost)) continue
                val taken = minOf(inner.amount, remaining)
                remaining -= taken
                if (inner.amount - taken <= 0) {
                    contents.setItem(slot, null)
                } else {
                    inner.amount -= taken
                    contents.setItem(slot, inner)
                }
            }
            meta.blockState = box
            item.itemMeta = meta
            leftovers.add(item)
        }
        return if (remaining == 0) leftovers else null
    }

    private fun giveBack(item: ItemStack) {
        player.inventory.addItem(item).values.forEach { player.world.dropItem(player.location, it) }
    }
}
