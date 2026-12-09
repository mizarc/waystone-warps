package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The stored "what was paid" text must survive odd input and never throw. */
class PaidCostsHostileTest {
    @Test
    fun roundTripKeepsHostileItemModelsThatHaveNoPipe() {
        val models = listOf("minecraft:thing", "a:b#c", "q\"uote", "ünï:cödé", "with space", "line\nbreak", "- dash", "{x}", "'s'")
        for (model in models) {
            val cost = PaymentCost(CostType.ITEM, "DIAMOND", model, 2.0)
            assertEquals(cost, PaidCosts.decode(PaidCosts.encode(cost)), model)
        }
    }

    @Test
    fun aPipeInsideAFieldCannotBeReadBackButNeverThrows() {
        assertNull(PaidCosts.decode(PaidCosts.encode(PaymentCost(CostType.ITEM, "DI|AMOND", null, 1.0))))
        assertNull(PaidCosts.decode(PaidCosts.encode(PaymentCost(CostType.ITEM, "DIAMOND", "a|b", 1.0))))
    }

    @Test
    fun garbageIsNullAndNeverThrows() {
        val garbage = listOf(null, "", " ", "|", "||||", "|||||", "NOPE||||1|", "ITEM|X||1", "a|b|c|d|e|f|g",
            "MONEY|||x|", "MONEY|||abc|", "\u0000|\u0000|\u0000|\u0000|\u0000")
        for (text in garbage) assertNull(PaidCosts.decode(text), text)
    }

    @Test
    fun zeroNegativeAndNotANumberAmountsAreRejected() {
        for (amount in listOf("0", "0.0", "-1", "-0.5", "NaN", "1,5")) {
            assertNull(PaidCosts.decode("MONEY|||$amount|"), amount)
        }
    }

    @Test
    fun nonFiniteAmountsAreRejected() {
        assertNull(PaidCosts.decode("MONEY|||Infinity|"))
    }

    @Test
    fun theXpPointsAndThePayerSurviveAndThePayerDoesNotChangeTheCost() {
        val payer = UUID.randomUUID()
        val cost = PaymentCost(CostType.XP, "", null, 3.0, 30)
        val text = PaidCosts.encode(cost, payer)
        assertEquals(cost, PaidCosts.decode(text))
        assertEquals(payer, PaidCosts.payerOf(text))
    }

    @Test
    fun theWayAPayerIsReadRejectsMissingOrBrokenIds() {
        assertNull(PaidCosts.payerOf(null))
        assertNull(PaidCosts.payerOf(PaidCosts.NOTHING))
        assertNull(PaidCosts.payerOf(PaidCosts.encode(PaymentCost(CostType.MONEY, "", null, 1.0))))
        assertNull(PaidCosts.payerOf("MONEY|||5||not-a-uuid"))
    }
}
