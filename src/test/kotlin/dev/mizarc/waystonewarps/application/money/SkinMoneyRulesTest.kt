package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpSkin
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Skin prices, and who is paid back when a skin is replaced. */
class SkinMoneyRulesTest {
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    @Test
    fun aSkinChangedByAnotherPlayerRefundsTheOriginalPayer() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        assertEquals(UpdateWarpSkinResult.Success, w.skin.execute(b, warp.id, "M4"))
        assertEquals(listOf(a), w.ledger.refundedTo)
        assertEquals(3.0, w.ledger.refundedCosts.single().amount)
        assertEquals(b, PaidCosts.payerOf(warp.skinPaidCost))
    }

    @Test
    fun anOfflinePayerIsRefundedThroughTheQueue() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        w.ledger.offline += a
        w.skin.execute(b, warp.id, "M4")
        assertTrue(w.ledger.refundedCosts.isEmpty())
        assertEquals(3.0, w.queue.waiting[a]?.single()?.amount)
    }

    @Test
    fun withoutAQueueAnOfflinePayerIsRefundedToWhoChangedTheSkin() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        w.ledger.offline += a
        val noQueue = UpdateWarpSkin(w.repo, w.effects, w.source, w.ledger, w.effects)
        noQueue.execute(b, warp.id, "M4")
        assertEquals(listOf(b), w.ledger.refundedTo)
    }

    @Test
    fun aPriceSwitchedOffAfterPurchaseStillRefundsThePricePaid() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        val allFree = catalogOf(skinOf("F", SkinCost.FREE), skinOf("M3", SkinCost.FREE), skinOf("M4", SkinCost.FREE))
        val source = object : SkinCatalogSource {
            override val catalog = allFree
            override val baseCatalog = w.source.baseCatalog
        }
        val charged = w.ledger.charged
        UpdateWarpSkin(w.repo, w.effects, source, w.ledger, w.effects, w.queue).execute(a, warp.id, "M4")
        assertEquals(charged, w.ledger.charged)
        assertEquals(3.0, w.ledger.refundedCosts.single().amount)
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
    }

    @Test
    fun anUnaffordableSkinChangesNothingAndChargesNothing() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.ledger.affordable = false
        assertIs<UpdateWarpSkinResult.CannotAfford>(w.skin.execute(a, warp.id, "M3"))
        assertEquals("F", warp.block)
        assertNull(warp.skinPaidCost)
        assertEquals(0.0, w.ledger.charged)
    }

    @Test
    fun aFailedSaveRefundsTheChargeAndRestoresTheWaystone() {
        val w = MoneyWorld()
        val warp = w.created(a)
        val failing = UpdateWarpSkin(FailingUpdateRepo(w.repo), w.effects, w.source, w.ledger, w.effects, w.queue)
        assertFailsWith<IllegalStateException> { failing.execute(a, warp.id, "M3") }
        assertEquals("F", warp.block)
        assertNull(warp.skinPaidCost)
        assertEquals(w.ledger.charged, w.ledger.refunded)
    }

    @Test
    fun anAdminFreeChangeGivesUpThePreviousPaymentWithoutARefund() {
        val w = MoneyWorld()
        val warp = w.created(a)
        w.skin.execute(a, warp.id, "M3")
        w.skin.execute(b, warp.id, "M4", free = true)
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
        assertTrue(w.ledger.refundedCosts.isEmpty())
        assertEquals(3.0, w.ledger.charged)
    }

    @Test
    fun aSelfSkinWithNothingRecordedRefundsNothing() {
        val w = MoneyWorld(catalogOf(skinOf("F", SkinCost.FREE), skinOf("SA", SkinCost.self("SA"))))
        val warp = w.created(a)
        warp.block = "SA"
        warp.skinPaidCost = PaidCosts.NOTHING
        assertEquals(UpdateWarpSkinResult.Success, w.skin.execute(a, warp.id, "F"))
        assertTrue(w.ledger.refundedCosts.isEmpty() && w.queue.waiting.isEmpty())
    }

    @Test
    fun aSelfSkinWithNoRecordAtAllGivesTheBlockBackOnce() {
        val w = MoneyWorld(catalogOf(skinOf("F", SkinCost.FREE), skinOf("SA", SkinCost.self("SA"))))
        val warp = w.created(a)
        warp.block = "SA"
        warp.skinPaidCost = null
        w.skin.execute(a, warp.id, "F")
        val back = w.ledger.refundedCosts.single()
        assertEquals(CostType.ITEM, back.type)
        assertEquals("SA", back.item)
        assertEquals(1.0, back.amount)
        w.skin.execute(a, warp.id, "SA")
        w.skin.execute(a, warp.id, "F")
        assertEquals(2, w.ledger.refundedCosts.size)
    }

    @Test
    fun theSameSkinIsUnchangedAndCostsNothing() {
        val w = MoneyWorld()
        val warp = w.created(a)
        assertEquals(UpdateWarpSkinResult.Unchanged, w.skin.execute(a, warp.id, "F"))
        assertEquals(0.0, w.ledger.charged)
    }
}
