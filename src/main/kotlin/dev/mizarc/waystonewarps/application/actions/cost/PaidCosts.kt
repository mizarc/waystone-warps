package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType

/**
 * Writes what a player paid for a waystone as text for storage on the waystone, and reads it back.
 * The form is `TYPE|item|itemModel|amount|xpPoints`, with the last field empty unless it was an experience cost.
 */
object PaidCosts {
    fun encode(cost: PaymentCost): String =
        listOf(cost.type.name, cost.item, cost.itemModel.orEmpty(), cost.amount.toString(), cost.xpPoints?.toString().orEmpty())
            .joinToString("|")

    /** Null if the text isn't something [encode] wrote, in which case nothing is refunded. */
    fun decode(text: String?): PaymentCost? {
        if (text.isNullOrBlank()) return null
        val parts = text.split("|")
        if (parts.size != 5) return null
        val type = runCatching { CostType.valueOf(parts[0]) }.getOrNull() ?: return null
        val amount = parts[3].toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
        return PaymentCost(type, parts[1], parts[2].takeIf { it.isNotEmpty() }, amount, parts[4].toIntOrNull())
    }
}
