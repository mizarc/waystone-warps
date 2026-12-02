package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID

/**
 * Pays a player back when they remove a waystone that cost something past their free limit.
 *
 * What is given back is exactly what was paid for that waystone, which is stored on it when it is placed. Changing
 * the cost settings or a player's limit later therefore can't pay out more than was taken. Waystones placed before
 * this was recorded, and free ones, refund nothing.
 */
class RefundExtraWarpCost(
    private val paymentService: PaymentService,
    private val configService: ConfigService
) {
    /** Returns what was refunded to [playerId], or null if nothing was. */
    fun execute(playerId: UUID, warp: Warp): PaymentCost? {
        if (!configService.isExtraWarpCostRefund()) return null
        val paid = PaidCosts.decode(warp.paidCost) ?: return null
        paymentService.refund(playerId, paid)
        return paid
    }
}
