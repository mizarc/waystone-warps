package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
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

    @Test
    fun thePayerSurvivesStorageAndDoesNotChangeTheCost() {
        val cost = PaymentCost(CostType.XP, "ENDER_PEARL", null, 5.0, 485)
        val payer = UUID.randomUUID()
        val text = PaidCosts.encode(cost, payer)
        assertEquals(cost, PaidCosts.decode(text))
        assertEquals(payer, PaidCosts.payerOf(text))
    }

    @Test
    fun recordsWithoutAPayerHaveNone() {
        val text = PaidCosts.encode(PaymentCost(CostType.ITEM, "DIAMOND", null, 7.0))
        assertNull(PaidCosts.payerOf(text))
        assertNull(PaidCosts.payerOf(null))
        assertNull(PaidCosts.payerOf("ITEM|DIAMOND||7.0||not-a-uuid"))
    }

    @Test
    fun theNothingPaidMarkerRefundsNothingAndHasNoPayer() {
        assertNull(PaidCosts.decode(PaidCosts.NOTHING))
        assertNull(PaidCosts.payerOf(PaidCosts.NOTHING))
    }
}
