package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.application.results.PaymentCost
import java.util.UUID

/**
 * Takes payment from, and pays back, players. A cost can be items, experience levels or money.
 */
interface PaymentService {
    /** Whether the player has enough of the cost to pay it. */
    fun canAfford(playerId: UUID, cost: PaymentCost): Boolean

    /** Takes the cost from the player. Returns false, taking nothing, if they can't afford it. */
    fun charge(playerId: UUID, cost: PaymentCost): Boolean

    /** Whether the player has [points] experience points in total (levels and progress together). */
    fun canAffordXpPoints(playerId: UUID, points: Int): Boolean

    /** Takes [points] experience points. Returns false, taking nothing, if the player doesn't have that many. */
    fun chargeXpPoints(playerId: UUID, points: Int): Boolean

    /** Whether the player is online, which is the only time a refund can be handed to them. */
    fun isOnline(playerId: UUID): Boolean = true

    /** Whether money costs can be paid at all, which needs Vault and an economy plugin. */
    fun hasEconomy(): Boolean = true

    /** Gives the cost back to the player. An experience cost that carries its points is returned as those points. */
    fun refund(playerId: UUID, cost: PaymentCost)

    /**
     * How many experience points taking [levels] levels from the player right now would remove. Levels are worth more
     * points the higher they are, so this is what has to be given back to undo it fairly.
     */
    fun xpPointsForLevels(playerId: UUID, levels: Int): Int

    /** A money amount written the way the economy plugin writes it. */
    fun formatMoney(amount: Double): String
}
