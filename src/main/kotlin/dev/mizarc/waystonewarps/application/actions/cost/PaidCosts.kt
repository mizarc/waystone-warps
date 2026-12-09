package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID

/**
 * Writes what a player paid for a waystone as text for storage on the waystone, and reads it back.
 * The form is `TYPE|item|itemModel|amount|xpPoints`, with the xpPoints field empty unless it was an experience cost.
 * A skin payment may carry a sixth field, the UUID of the player who paid, so a refund can go back to them.
 *
 * [NOTHING] is stored when a change was deliberately free (creative mode), so it can be told apart from a waystone
 * with no record at all, which a SELF skin treats as "one of its own block was paid".
 */
object PaidCosts {
    /** Recorded when nothing was paid on purpose. Reads back as no cost, so nothing is ever refunded for it. */
    const val NOTHING = "NONE"

    fun encode(cost: PaymentCost, payer: UUID? = null): String =
        (listOf(cost.type.name, cost.item, cost.itemModel.orEmpty(), cost.amount.toString(), cost.xpPoints?.toString().orEmpty()) +
            listOfNotNull(payer?.toString()))
            .joinToString("|")

    /** Null if the text isn't something [encode] wrote, in which case nothing is refunded. */
    fun decode(text: String?): PaymentCost? {
        if (text.isNullOrBlank()) return null
        val parts = text.split("|")
        if (parts.size != 5 && parts.size != 6) return null
        val type = runCatching { CostType.valueOf(parts[0]) }.getOrNull() ?: return null
        val amount = parts[3].toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() } ?: return null
        return PaymentCost(type, parts[1], parts[2].takeIf { it.isNotEmpty() }, amount, parts[4].toIntOrNull())
    }

    /** Who paid, if the text records it. Older records and the extra-waystone cost don't. */
    fun payerOf(text: String?): UUID? {
        if (text.isNullOrBlank()) return null
        val parts = text.split("|")
        if (parts.size != 6) return null
        return runCatching { UUID.fromString(parts[5]) }.getOrNull()
    }
}
