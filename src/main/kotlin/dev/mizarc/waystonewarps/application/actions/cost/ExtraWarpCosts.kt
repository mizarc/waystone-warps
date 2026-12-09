package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/**
 * The maths for what extra waystones cost.
 */
object ExtraWarpCosts {
    /** Money is capped here so a price that grows past the largest double cannot make BigDecimal throw. */
    private const val MAX_MONEY = 1e15

    /**
     * The amount charged for an extra waystone.
     *
     * @param extraIndex How many extra waystones the player already has past their free limit, so 0 is the first one.
     * @param start The cost of the first extra waystone.
     * @param increase What each step adds (additive) or multiplies by (multiplicative and rounded).
     * @param scaleEvery How many extra waystones go by between steps. 0 means the cost never changes.
     * @param type Items and levels are charged in whole numbers, money in cents.
     */
    fun amountFor(extraIndex: Int, start: Double, increase: Double, scaleEvery: Int,
                  mode: ExtraCostScaleMode, type: CostType): Double {
        val steps = if (scaleEvery <= 0) 0 else extraIndex / scaleEvery
        val safeStart = start.coerceAtLeast(0.0)
        val safeIncrease = increase.coerceAtLeast(0.0)

        // The running value is never rounded, only what the player ends up paying
        val value = when (mode) {
            ExtraCostScaleMode.ADDITIVE -> safeStart + safeIncrease * steps
            ExtraCostScaleMode.MULTIPLICATIVE, ExtraCostScaleMode.ROUNDED -> safeStart * safeIncrease.pow(steps)
        }

        if (type == CostType.MONEY) {
            return BigDecimal(if (value.isNaN()) 0.0 else value.coerceAtMost(MAX_MONEY)).setScale(2, RoundingMode.HALF_UP).toDouble()
        }
        return when (mode) {
            // The small allowance stops 11.000000000000002 from becoming 12
            ExtraCostScaleMode.ADDITIVE, ExtraCostScaleMode.MULTIPLICATIVE -> ceil(value - 1e-9)
            ExtraCostScaleMode.ROUNDED -> floor(value + 0.5 + 1e-9)
        }.coerceAtLeast(0.0) + 0.0 // + 0.0 turns a negative zero (ceil of a tiny negative) into a plain 0.0
    }
}
