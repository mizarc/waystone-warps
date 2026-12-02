package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PaymentService
import java.util.UUID

/**
 * Pays a player back when they remove an extra waystone. Call this after the waystone has been removed.
 *
 * Removing a waystone drops the player back to the cost tier it was bought at, so the refund is exactly what their
 * next waystone would cost. Placing it again costs the same amount, so nothing can be gained by repeating it.
 */
class RefundExtraWarpCost(
    private val calculateExtraWarpCost: CalculateExtraWarpCost,
    private val paymentService: PaymentService,
    private val configService: ConfigService
) {
    /** Returns what was refunded, or null if nothing was. */
    fun execute(playerId: UUID): PaymentCost? {
        if (!configService.isExtraWarpCostRefund()) return null
        val result = calculateExtraWarpCost.execute(playerId) as? ExtraWarpCostResult.Required ?: return null
        paymentService.refund(playerId, result.cost)
        return result.cost
    }
}
