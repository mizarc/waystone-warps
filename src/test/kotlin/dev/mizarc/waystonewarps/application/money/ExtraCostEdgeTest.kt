package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.actions.cost.ExtraWarpCosts
import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Edge inputs of the extra waystone price: it must stay a sane, non-negative number. */
class ExtraCostEdgeTest {
    @Test
    fun aHugeScaleNeverThrowsForMoney() {
        val v = ExtraWarpCosts.amountFor(400, 1.0, 10.0, 1, ExtraCostScaleMode.MULTIPLICATIVE, CostType.MONEY)
        assertTrue(v >= 0.0)
    }

    @Test
    fun negativeInputsGiveAPlainZeroNeverNegativeOrNegativeZero() {
        for (mode in ExtraCostScaleMode.values()) for (type in CostType.values()) {
            val v = ExtraWarpCosts.amountFor(3, -5.0, -3.0, 1, mode, type)
            assertEquals(0.0, v, "$mode $type")
            assertTrue(1.0 / v > 0.0, "$mode $type is negative zero")
        }
    }

    @Test
    fun moneyAlwaysHasAtMostTwoDecimals() {
        val random = java.util.Random(5)
        repeat(200) {
            val v = ExtraWarpCosts.amountFor(random.nextInt(20), random.nextDouble() * 50, random.nextDouble() * 3,
                1 + random.nextInt(4), ExtraCostScaleMode.values()[random.nextInt(3)], CostType.MONEY)
            assertTrue(abs(v * 100 - (v * 100).roundToLong()) < 1e-6, "$v")
        }
    }

    @Test
    fun aScaleEveryOfZeroOrLessNeverScales() {
        for (every in listOf(0, -1)) {
            assertEquals(7.0, ExtraWarpCosts.amountFor(50, 7.0, 3.0, every, ExtraCostScaleMode.ADDITIVE, CostType.ITEM))
        }
    }
}
