package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.application.results.PaymentCost
import java.util.UUID

/**
 * Refunds that are waiting for a player who was offline when they became due, for example when an admin removes
 * their extra waystone. They are paid out the next time the player joins.
 */
interface PendingRefunds {
    /** Keeps [cost] for [playerId] until they next join. */
    fun add(playerId: UUID, cost: PaymentCost)

    /** Removes and returns everything waiting for [playerId]. */
    fun take(playerId: UUID): List<PaymentCost>
}
