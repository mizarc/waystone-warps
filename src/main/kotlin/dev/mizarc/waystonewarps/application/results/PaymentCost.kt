package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType

/**
 * Something a player pays. [amount] is whole for items and experience levels.
 *
 * @property item The name of the item for an item cost, which is the material.
 * @property itemModel If set, only items with exactly this item model count for an item cost.
 * @property xpPoints For an experience cost that was actually paid, the experience points the levels were worth when
 * they were taken. Levels are worth more points the higher they are, so a refund has to give back points.
 */
data class PaymentCost(
    val type: CostType,
    val item: String,
    val itemModel: String?,
    val amount: Double,
    val xpPoints: Int? = null
) {
    /** The amount as a whole number, for items and levels. */
    val wholeAmount: Int get() = amount.toInt()
}
