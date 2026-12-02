package dev.mizarc.waystonewarps.interaction.utils

import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.CompassMeta

/** The hand holding a compass, checking the main hand first, or null if neither hand has one. */
fun Player.compassHand(): EquipmentSlot? = when {
    inventory.itemInMainHand.type == Material.COMPASS -> EquipmentSlot.HAND
    inventory.itemInOffHand.type == Material.COMPASS -> EquipmentSlot.OFF_HAND
    else -> null
}

/** The item in the main hand, or the off hand if the main hand is empty. Null if both hands are empty. */
fun Player.heldItem(): ItemStack? {
    val main = inventory.itemInMainHand
    if (main.type != Material.AIR) return main
    val off = inventory.itemInOffHand
    return if (off.type != Material.AIR) off else null
}

/**
 * Points a compass the player is holding at [target], without it following a lodestone. A single compass is changed
 * in place. If they hold several, one is bound and the rest stay in their stack. Returns false if no compass is held.
 */
fun Player.bindHeldCompass(target: Location): Boolean {
    val hand = compassHand() ?: return false
    val held = if (hand == EquipmentSlot.HAND) inventory.itemInMainHand else inventory.itemInOffHand

    val bound = ItemStack(Material.COMPASS)
    val meta = bound.itemMeta as CompassMeta
    meta.lodestone = target
    meta.isLodestoneTracked = false
    bound.itemMeta = meta

    if (held.amount > 1) {
        held.amount -= 1
        inventory.addItem(bound).values.forEach { world.dropItem(location, it) }
    } else if (hand == EquipmentSlot.HAND) {
        inventory.setItemInMainHand(bound)
    } else {
        inventory.setItemInOffHand(bound)
    }
    return true
}
