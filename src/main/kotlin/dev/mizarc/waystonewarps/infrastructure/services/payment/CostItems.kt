package dev.mizarc.waystonewarps.infrastructure.services.payment

import dev.mizarc.waystonewarps.application.results.PaymentCost
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.key.Key
import org.bukkit.Material
import org.bukkit.inventory.ItemStack

/** Works out which items count towards an item cost. */
object CostItems {
    /** The material of an item cost. A name that isn't a material falls back to an ender pearl. */
    fun material(cost: PaymentCost): Material = runCatching { Material.valueOf(cost.item) }.getOrDefault(Material.ENDER_PEARL)

    /** Whether [item] is the item the cost asks for, including its item model if the cost has one. */
    fun matches(item: ItemStack?, cost: PaymentCost): Boolean {
        if (item == null || item.type != material(cost)) return false
        val model = cost.itemModel ?: return true
        val itemModel = item.getData(DataComponentTypes.ITEM_MODEL) ?: return false
        return itemModel == Key.key(model)
    }

    /** A stack of the cost's item, with its item model set if the cost has one. */
    fun create(cost: PaymentCost, amount: Int): ItemStack {
        val item = ItemStack(material(cost), amount)
        cost.itemModel?.let { item.setData(DataComponentTypes.ITEM_MODEL, Key.key(it)) }
        return item
    }
}
