package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkinPreviewTest {
    private val item = { amount: Double -> SkinCost(SkinCostType.ITEM, "minecraft:diamond", amount) }

    @Test
    fun freeSkinsApplyWithoutConfirmation() {
        assertFalse(SkinPreview.needsConfirmation(SkinCost.FREE, free = false))
    }

    @Test
    fun costedSkinsAskToConfirmExceptInCreative() {
        for (cost in listOf(SkinCost.self("STONE"), item(1.0), SkinCost(SkinCostType.XP_LEVELS, null, 2.0),
            SkinCost(SkinCostType.XP_POINTS, null, 30.0), SkinCost(SkinCostType.MONEY, null, 5.0))) {
            assertTrue(SkinPreview.needsConfirmation(cost, free = false), cost.type.name)
            assertFalse(SkinPreview.needsConfirmation(cost, free = true), cost.type.name)
        }
    }

    @Test
    fun costSlotShowsTheItemWhenItFitsOneStack() {
        assertEquals(CostSlot.ITEM, SkinPreview.costSlot(SkinCost.self("STONE"), false, 64))
        assertEquals(CostSlot.ITEM, SkinPreview.costSlot(item(64.0), false, 64))
        assertEquals(CostSlot.ITEM, SkinPreview.costSlot(item(16.0), false, 16))
    }

    @Test
    fun costSlotIsPaperForMoreThanOneStackExperienceAndMoney() {
        assertEquals(CostSlot.PAPER, SkinPreview.costSlot(item(65.0), false, 64))
        assertEquals(CostSlot.PAPER, SkinPreview.costSlot(item(17.0), false, 16))
        assertEquals(CostSlot.PAPER, SkinPreview.costSlot(SkinCost(SkinCostType.XP_LEVELS, null, 1.0), false, 64))
        assertEquals(CostSlot.PAPER, SkinPreview.costSlot(SkinCost(SkinCostType.XP_POINTS, null, 1.0), false, 64))
        assertEquals(CostSlot.PAPER, SkinPreview.costSlot(SkinCost(SkinCostType.MONEY, null, 1.0), false, 64))
    }

    @Test
    fun costSlotIsEmptyWhenNothingIsCharged() {
        assertEquals(CostSlot.NONE, SkinPreview.costSlot(SkinCost.FREE, false, 64))
        assertEquals(CostSlot.NONE, SkinPreview.costSlot(item(3.0), true, 64))
    }

    @Test
    fun blocksFillTheMiddleOfTheRowInOrder() {
        val columns = List(SkinPreview.BLOCK_COUNT) { SkinPreview.blockColumn(it) }
        assertEquals(listOf(2, 3, 4, 5, 6), columns)
        val used = columns + SkinPreview.BORDER_COLUMNS + SkinPreview.BACK_COLUMN + SkinPreview.COST_COLUMN
        assertEquals(9, used.toSet().size)
        assertTrue(used.all { it in 0..8 })
    }
}
