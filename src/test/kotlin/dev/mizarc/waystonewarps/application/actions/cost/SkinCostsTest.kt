package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SkinCostsTest {
    @Test
    fun freeIsNothing() {
        assertNull(SkinCosts.toPayment(SkinCost.FREE))
    }

    @Test
    fun selfIsOneOfTheBlock() {
        val p = SkinCosts.toPayment(SkinCost.self("stone_bricks"))!!
        assertEquals(CostType.ITEM, p.type)
        assertEquals("STONE_BRICKS", p.item)
        assertEquals(1, p.wholeAmount)
    }

    @Test
    fun itemUsesMaterialName() {
        val p = SkinCosts.toPayment(SkinCost(SkinCostType.ITEM, "minecraft:oak_log", 3.0))!!
        assertEquals("OAK_LOG", p.item)
        assertEquals(3, p.wholeAmount)
    }

    @Test
    fun badItemIdIsNothing() {
        assertNull(SkinCosts.toPayment(SkinCost(SkinCostType.ITEM, "other:thing", 3.0)))
    }

    @Test
    fun xpLevelsAndPoints() {
        val levels = SkinCosts.toPayment(SkinCost(SkinCostType.XP_LEVELS, null, 5.0))!!
        assertEquals(CostType.XP, levels.type)
        assertNull(levels.xpPoints)
        val points = SkinCosts.toPayment(SkinCost(SkinCostType.XP_POINTS, null, 30.0))!!
        assertEquals(30, points.xpPoints)
    }

    @Test
    fun moneyKeepsAmount() {
        assertEquals(2.5, SkinCosts.toPayment(SkinCost(SkinCostType.MONEY, null, 2.5))!!.amount)
    }
}
