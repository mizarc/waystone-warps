package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestPendingRefunds
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Refunds move real items, XP and money, so every way they could pay out the wrong thing is pinned here. */
class RefundExtraWarpCostTest {
    private val owner = UUID.randomUUID()
    private val config = TestConfig()
    private val payments = TestPayments()
    private val pending = TestPendingRefunds()
    private val action = RefundExtraWarpCost(payments, config, pending)

    private fun warpPaid(cost: PaymentCost?) = testWarp(owner).also { it.paidCost = cost?.let(PaidCosts::encode) }

    @Test
    fun onlineOwnerGetsBackExactlyWhatWasPaid() {
        val paid = PaymentCost(CostType.ITEM, "DIAMOND", null, 3.0)
        assertEquals(paid, action.execute(owner, warpPaid(paid)))
        assertEquals(listOf(paid), payments.refunded)
        assertTrue(pending.waiting.isEmpty())
    }

    @Test
    fun refundIsWhatWasStoredNotWhatTheConfigSaysNow() {
        val paid = PaymentCost(CostType.ITEM, "DIAMOND", null, 2.0)
        val warp = warpPaid(paid)
        config.extraCostStart = 64.0 // settings changed after the waystone was placed
        config.extraCostItem = "NETHERITE_INGOT"
        action.execute(owner, warp)
        assertEquals(listOf(paid), payments.refunded)
    }

    @Test
    fun experienceIsGivenBackAsThePointsThatWereTaken() {
        val paid = PaymentCost(CostType.XP, "ENDER_PEARL", null, 5.0, xpPoints = 485)
        action.execute(owner, warpPaid(paid))
        assertEquals(485, payments.refunded.single().xpPoints)
    }

    @Test
    fun nothingIsRefundedWhenTheOptionIsOff() {
        config.extraCostRefund = false
        assertNull(action.execute(owner, warpPaid(PaymentCost(CostType.ITEM, "DIAMOND", null, 3.0))))
        assertTrue(payments.refunded.isEmpty() && pending.waiting.isEmpty())
    }

    @Test
    fun freeOrUnreadableRecordsRefundNothing() {
        for (stored in listOf(null, "", "garbage", "NOPE|DIAMOND||5.0|", "ITEM|DIAMOND||0.0|")) {
            val warp = testWarp(owner).also { it.paidCost = stored }
            assertNull(action.execute(owner, warp), "stored=$stored")
        }
        assertTrue(payments.refunded.isEmpty() && pending.waiting.isEmpty())
    }

    @Test
    fun offlineOwnerIsQueuedNotPaidAndGetsItOnJoin() {
        payments.online = false
        val paid = PaymentCost(CostType.ITEM, "DIAMOND", null, 3.0)
        assertNull(action.execute(owner, warpPaid(paid)))
        assertTrue(payments.refunded.isEmpty())
        assertEquals(listOf(paid), pending.take(owner))
        assertTrue(pending.take(owner).isEmpty(), "taking must empty the queue so nothing is paid twice")
    }

    @Test
    fun offlineRefundsForTheSameOwnerStackUp() {
        payments.online = false
        val a = PaymentCost(CostType.ITEM, "DIAMOND", null, 1.0)
        val b = PaymentCost(CostType.MONEY, "", null, 12.5)
        action.execute(owner, warpPaid(a))
        action.execute(owner, warpPaid(b))
        assertEquals(listOf(a, b), pending.take(owner))
    }

    @Test
    fun offlineWithNoQueueDoesNotCrashOrPay() {
        payments.online = false
        val noQueue = RefundExtraWarpCost(payments, config)
        assertNull(noQueue.execute(owner, warpPaid(PaymentCost(CostType.ITEM, "DIAMOND", null, 3.0))))
        assertTrue(payments.refunded.isEmpty())
    }
}
