package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.PendingRefunds
import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID

/**
 * Pays a player back when a waystone that cost something past their free limit is removed.
 *
 * What is given back is exactly what was paid for that waystone, which is stored on it when it is placed. Changing
 * the cost settings or a player's limit later therefore can't pay out more than was taken. Waystones placed before
 * this was recorded, and free ones, refund nothing.
 *
 * A player who is offline can't be handed items or experience, so their refund is kept and paid when they next join.
 */
class RefundExtraWarpCost(
    private val paymentService: PaymentService,
    private val configService: ConfigService,
    private val pendingRefunds: PendingRefunds? = null
) {
    /**
     * Returns what was refunded to [playerId] right now, or null if nothing was. Nothing is also returned when the
     * refund had to wait for an offline player.
     */
    fun execute(playerId: UUID, warp: Warp): PaymentCost? {
        if (!configService.isExtraWarpCostRefund()) return null
        val paid = PaidCosts.decode(warp.paidCost) ?: return null
        if (paymentService.isOnline(playerId)) {
            paymentService.refund(playerId, paid)
            return paid
        }
        pendingRefunds?.add(playerId, paid)
        return null
    }
}
