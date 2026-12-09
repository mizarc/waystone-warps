package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What extra waystones cost, what is recorded, and what a refund gives back. */
class ExtraWarpMoneyRulesTest {
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    @Test
    fun theFirstWaystoneIsFreeAndEachExtraOneCostsMore() {
        val w = MoneyWorld()
        repeat(3) { w.newWarp(a) }
        assertEquals(listOf(5.0, 6.0), w.ledger.chargedCosts.map { it.amount })
        assertEquals(11.0, w.held())
    }

    @Test
    fun aRefundGivesBackWhatWasPaidEvenIfThePriceChangedSince() {
        val w = MoneyWorld()
        w.created(a)
        val paid = w.created(a)
        w.config.extraCostStart = 50.0
        assertEquals(5.0, w.refund.execute(a, paid)?.amount)
        assertEquals(listOf(5.0), w.ledger.refundedCosts.map { it.amount })
    }

    @Test
    fun aRefundForAnOfflineOwnerIsQueuedAndPaidExactlyOnceAtJoin() {
        val w = MoneyWorld()
        w.created(a)
        val paid = w.created(a)
        w.ledger.offline += a
        assertNull(w.refund.execute(a, paid))
        assertTrue(w.ledger.refundedCosts.isEmpty())
        assertEquals(1, w.queue.waiting[a]?.size)
        w.join(a)
        assertEquals(1, w.ledger.refundedCosts.size)
        w.join(a)
        assertEquals(1, w.ledger.refundedCosts.size)
    }

    @Test
    fun withRefundSwitchedOffNothingIsRefundedOrQueued() {
        val w = MoneyWorld()
        w.created(a)
        val paid = w.created(a)
        w.config.extraCostRefund = false
        assertNull(w.refund.execute(a, paid))
        assertTrue(w.ledger.refundedCosts.isEmpty() && w.queue.waiting.isEmpty())
    }

    @Test
    fun aWaystoneThatCostNothingRefundsNothing() {
        val w = MoneyWorld()
        val free = w.created(a)
        assertNull(free.paidCost)
        assertNull(w.refund.execute(a, free))
        assertTrue(w.ledger.refundedCosts.isEmpty())
    }

    @Test
    fun transferringClearsTheExtraCostButKeepsTheSkinCostAndItsPayer() {
        val w = MoneyWorld()
        w.created(a)
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        assertIs<TransferWarpResult.Success>(w.transfer.execute(warp.id, b))
        assertNull(warp.paidCost)
        assertEquals(3.0, PaidCosts.decode(warp.skinPaidCost)?.amount)
        assertEquals(a, PaidCosts.payerOf(warp.skinPaidCost))
    }

    @Test
    fun anItemCostNeedsTheMenuFirstAndChargesNothing() {
        val w = MoneyWorld()
        w.config.extraCostType = CostType.ITEM
        w.created(a)
        val result = w.newWarp(a)
        assertIs<CreateWarpResult.PaymentRequired>(result)
        assertTrue(w.ledger.chargedCosts.isEmpty())
        assertEquals(1, w.repo.warps.size)
    }

    @Test
    fun anItemCostCollectedByTheCallerIsNotChargedAgainNorRefundedWhenCreationFails() {
        val w = MoneyWorld()
        w.config.extraCostType = CostType.ITEM
        w.created(a)
        val ok = w.create.execute(a, "X", Position3D(900, 1, 1), w.worldId, "F",
            itemPayment = CreateWarp.ItemPayment.ALREADY_COLLECTED)
        val warp = (ok as CreateWarpResult.Success).warp
        assertEquals(CostType.ITEM, PaidCosts.decode(warp.paidCost)?.type)
        assertTrue(w.ledger.chargedCosts.isEmpty())
        w.repo.failOnAdd = IllegalStateException("db")
        assertFailsWith<IllegalStateException> {
            w.create.execute(a, "Y", Position3D(901, 1, 1), w.worldId, "F", itemPayment = CreateWarp.ItemPayment.ALREADY_COLLECTED)
        }
        assertTrue(w.ledger.refundedCosts.isEmpty())
    }

    @Test
    fun anXpCostRecordsThePointsSoARefundReturnsThem() {
        val w = MoneyWorld()
        w.config.extraCostType = CostType.XP
        w.config.extraCostStart = 2.0
        w.config.extraCostIncrease = 0.0
        w.created(a)
        val paid = w.created(a)
        assertEquals(20, PaidCosts.decode(paid.paidCost)?.xpPoints)
        w.refund.execute(a, paid)
        assertEquals(20, w.ledger.refundedCosts.single().xpPoints)
    }

    @Test
    fun aCreativeCreationRecordsNothingPaidForTheSkin() {
        val w = MoneyWorld()
        val warp = (w.newWarp(a, creative = true) as CreateWarpResult.Success).warp
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
    }
}
