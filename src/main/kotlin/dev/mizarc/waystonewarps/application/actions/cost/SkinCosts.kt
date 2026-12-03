package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostParser
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType

/** Turns a skin's cost into the [PaymentCost] the payment service takes and refunds. */
object SkinCosts {
    /**
     * What a player pays for [cost], or null if nothing (free, or something that cannot be paid).
     * Experience points are written as an XP cost whose `xpPoints` equals the amount, so refunds return exactly those points.
     */
    fun toPayment(cost: SkinCost): PaymentCost? {
        return when (cost.type) {
            SkinCostType.FREE -> null
            SkinCostType.SELF -> {
                val block = cost.item ?: return null
                PaymentCost(CostType.ITEM, block.uppercase(), null, 1.0)
            }
            SkinCostType.ITEM -> {
                val material = SkinCostParser.materialOf(cost.item) ?: return null
                PaymentCost(CostType.ITEM, material, null, cost.amount)
            }
            SkinCostType.XP_LEVELS -> PaymentCost(CostType.XP, "", null, cost.amount)
            SkinCostType.XP_POINTS -> PaymentCost(CostType.XP, "", null, cost.amount, cost.amount.toInt())
            SkinCostType.MONEY -> PaymentCost(CostType.MONEY, "", null, cost.amount)
        }
    }
}
