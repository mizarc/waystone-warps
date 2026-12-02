package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PaidCostsTest {
    @Test
    fun itemCostSurvivesStorage() {
        val cost = PaymentCost(CostType.ITEM, "DIAMOND", null, 7.0)
        assertEquals(cost, PaidCosts.decode(PaidCosts.encode(cost)))
    }

    @Test
    fun itemModelAndXpPointsSurviveStorage() {
        val item = PaymentCost(CostType.ITEM, "PAPER", "mypack:token", 3.0)
        assertEquals(item, PaidCosts.decode(PaidCosts.encode(item)))
        val xp = PaymentCost(CostType.XP, "ENDER_PEARL", null, 5.0, 485)
        assertEquals(xp, PaidCosts.decode(PaidCosts.encode(xp)))
    }

    @Test
    fun anythingUnreadableRefundsNothing() {
        assertNull(PaidCosts.decode(null))
        assertNull(PaidCosts.decode(""))
        assertNull(PaidCosts.decode("garbage"))
        assertNull(PaidCosts.decode("NOPE|DIAMOND||5.0|"))
        assertNull(PaidCosts.decode("ITEM|DIAMOND||-5.0|"))
        assertNull(PaidCosts.decode("ITEM|DIAMOND||0.0|"))
    }
}
