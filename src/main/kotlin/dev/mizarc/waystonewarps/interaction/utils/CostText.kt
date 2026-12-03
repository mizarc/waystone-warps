package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.actions.cost.SkinCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.infrastructure.services.payment.CostItems
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import java.util.UUID

/** Writes costs out for players, like "7x Diamond", "3 XP levels" or whatever the economy shows for money. */
object CostText {
    fun describe(cost: PaymentCost, playerId: UUID, localizationProvider: LocalizationProvider, paymentService: PaymentService): String {
        return when (cost.type) {
            CostType.ITEM -> localizationProvider.get(playerId, LocalizationKeys.COST_FORMAT_ITEM, cost.wholeAmount, itemName(cost))
            CostType.XP -> localizationProvider.get(
                playerId,
                if (cost.wholeAmount == 1) LocalizationKeys.COST_FORMAT_XP_ONE else LocalizationKeys.COST_FORMAT_XP_MANY,
                cost.wholeAmount
            )
            CostType.MONEY -> paymentService.formatMoney(cost.amount)
        }
    }

    /**
     * Writes a skin's cost: "Free", the skin's own block for a SELF cost, experience points as points, and anything
     * else the way [describe] does.
     */
    fun describeSkin(cost: SkinCost, playerId: UUID, localizationProvider: LocalizationProvider, paymentService: PaymentService): String {
        val payment = SkinCosts.toPayment(cost) ?: return localizationProvider.get(playerId, LocalizationKeys.COST_FORMAT_FREE)
        return when (cost.type) {
            SkinCostType.SELF -> itemName(payment)
            SkinCostType.XP_POINTS -> localizationProvider.get(
                playerId,
                if (payment.wholeAmount == 1) LocalizationKeys.COST_FORMAT_XP_POINTS_ONE else LocalizationKeys.COST_FORMAT_XP_POINTS_MANY,
                payment.wholeAmount
            )
            else -> describe(payment, playerId, localizationProvider, paymentService)
        }
    }

    /** The cost's item in words, such as "Ender Pearl". */
    fun itemName(cost: PaymentCost): String {
        return CostItems.material(cost).name.lowercase().split('_').joinToString(" ") { word ->
            word.replaceFirstChar { it.uppercase() }
        }
    }
}
