package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import kotlin.test.Test
import kotlin.test.assertEquals

class ExtraWarpCostsTest {
    private fun items(index: Int, mode: ExtraCostScaleMode, every: Int = 1, start: Double = 5.0, increase: Double = 1.2) =
        ExtraWarpCosts.amountFor(index, start, increase, every, mode, CostType.ITEM)

    @Test
    fun multiplicativeRoundsUp() {
        // 5, 6, 7.2, 8.64
        assertEquals(5.0, items(0, ExtraCostScaleMode.MULTIPLICATIVE))
        assertEquals(6.0, items(1, ExtraCostScaleMode.MULTIPLICATIVE))
        assertEquals(8.0, items(2, ExtraCostScaleMode.MULTIPLICATIVE))
        assertEquals(9.0, items(3, ExtraCostScaleMode.MULTIPLICATIVE))
    }

    @Test
    fun roundedGoesToTheNearestWholeNumber() {
        // 5, 6, 7.2, 8.64, 10.368
        assertEquals(5.0, items(0, ExtraCostScaleMode.ROUNDED))
        assertEquals(6.0, items(1, ExtraCostScaleMode.ROUNDED))
        assertEquals(7.0, items(2, ExtraCostScaleMode.ROUNDED))
        assertEquals(9.0, items(3, ExtraCostScaleMode.ROUNDED))
        assertEquals(10.0, items(4, ExtraCostScaleMode.ROUNDED))
    }

    @Test
    fun additiveAddsTheIncreaseAndRoundsUp() {
        // 5, 6.2, 7.4
        assertEquals(5.0, items(0, ExtraCostScaleMode.ADDITIVE))
        assertEquals(7.0, items(1, ExtraCostScaleMode.ADDITIVE))
        assertEquals(8.0, items(2, ExtraCostScaleMode.ADDITIVE))
    }

    @Test
    fun scalesOnlyEveryGivenNumberOfWarps() {
        assertEquals(5.0, items(0, ExtraCostScaleMode.MULTIPLICATIVE, every = 2))
        assertEquals(5.0, items(1, ExtraCostScaleMode.MULTIPLICATIVE, every = 2))
        assertEquals(6.0, items(2, ExtraCostScaleMode.MULTIPLICATIVE, every = 2))
        assertEquals(6.0, items(3, ExtraCostScaleMode.MULTIPLICATIVE, every = 2))
        assertEquals(8.0, items(4, ExtraCostScaleMode.MULTIPLICATIVE, every = 2))
    }

    @Test
    fun zeroMeansTheCostNeverScales() {
        assertEquals(5.0, items(7, ExtraCostScaleMode.MULTIPLICATIVE, every = 0))
    }

    @Test
    fun floatingPointNoiseDoesNotAddAnExtraItem() {
        // 10 * 1.1 is 11.000000000000002 in floating point
        assertEquals(11.0, items(1, ExtraCostScaleMode.MULTIPLICATIVE, start = 10.0, increase = 1.1))
    }

    @Test
    fun moneyKeepsCentsInsteadOfRoundingToWholeNumbers() {
        val money = { index: Int -> ExtraWarpCosts.amountFor(index, 5.0, 1.2, 1, ExtraCostScaleMode.MULTIPLICATIVE, CostType.MONEY) }
        assertEquals(7.2, money(2))
        assertEquals(8.64, money(3))
    }

    @Test
    fun negativeSettingsAreTreatedAsZero() {
        assertEquals(0.0, items(0, ExtraCostScaleMode.ADDITIVE, start = -3.0))
        assertEquals(5.0, items(3, ExtraCostScaleMode.ADDITIVE, increase = -2.0))
    }
}
