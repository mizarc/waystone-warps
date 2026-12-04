package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Ignore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateWarpSkinTest {
    private class FakePayments(var affordable: Boolean = true) : PaymentService {
        val charged = mutableListOf<PaymentCost>()
        val refunded = mutableListOf<PaymentCost>()
        val pointsCharged = mutableListOf<Int>()
        override fun canAfford(playerId: UUID, cost: PaymentCost) = affordable
        override fun charge(playerId: UUID, cost: PaymentCost): Boolean { if (!affordable) return false; charged += cost; return true }
        override fun canAffordXpPoints(playerId: UUID, points: Int) = affordable
        override fun chargeXpPoints(playerId: UUID, points: Int): Boolean { if (!affordable) return false; pointsCharged += points; return true }
        override fun refund(playerId: UUID, cost: PaymentCost) { refunded += cost }
        override fun xpPointsForLevels(playerId: UUID, levels: Int) = levels * 10
        override fun formatMoney(amount: Double) = amount.toString()
    }

    private class FakeRepo(val warp: Warp) : WarpRepository {
        var updates = 0
        override fun getAll() = setOf(warp)
        override fun getById(id: UUID) = if (id == warp.id) warp else null
        override fun getByPlayer(playerId: UUID) = listOf(warp)
        override fun getByWorld(worldId: UUID) = listOf(warp)
        override fun getByName(playerId: UUID, name: String) = warp
        override fun getByPosition(position: Position3D, worldId: UUID) = warp
        override fun add(warp: Warp) {}
        override fun update(warp: Warp) { updates++ }
        override fun remove(id: UUID) {}
    }

    private class FakeBuilder : StructureBuilderService {
        var updated = 0
        override fun spawnStructure(warp: Warp) {}
        override fun updateStructure(warp: Warp) { updated++ }
        override fun revertStructure(warp: Warp) {}
        override fun destroyStructure(warp: Warp) {}
    }

    private class FakeEvents : WarpEventPublisher {
        var modified = 0
        override fun warpCreated(warp: Warp) {}
        override fun warpDeleted(warp: Warp) {}
        override fun warpDiscovered(playerId: UUID, warpId: UUID) {}
        override fun warpModified(oldWarp: Warp, newWarp: Warp) { modified++ }
        override fun warpTeleported(playerId: UUID, warp: Warp) {}
        override fun warpUsed(playerId: UUID, warp: Warp) {}
    }

    private fun skin(key: String, cost: SkinCost) = Skin(key, "p", null, List(5) { key }, key, cost)
    private val catalog = SkinCatalog(listOf(SkinPack("p", "p", "", "STONE", listOf(
        skin("FREEONE", SkinCost.FREE),
        skin("SELFA", SkinCost.self("SELFA")),
        skin("SELFB", SkinCost.self("SELFB")),
        skin("LOGS", SkinCost(SkinCostType.ITEM, "minecraft:oak_log", 3.0)),
        skin("LEVELS", SkinCost(SkinCostType.XP_LEVELS, null, 2.0)),
        skin("POINTS", SkinCost(SkinCostType.XP_POINTS, null, 30.0))
    ))))
    private val source = object : SkinCatalogSource { override val catalog = this@UpdateWarpSkinTest.catalog }

    private val player = UUID.randomUUID()
    private fun fixture(block: String, paid: String? = null, affordable: Boolean = true): Triple<Warp, FakePayments, UpdateWarpSkin> {
        val warp = Warp(UUID.randomUUID(), player, Position3D(0, 0, 0), "w", block)
        warp.skinPaidCost = paid
        val pay = FakePayments(affordable)
        return Triple(warp, pay, UpdateWarpSkin(FakeRepo(warp), FakeBuilder(), source, pay, FakeEvents()))
    }

    @Test
    fun freeToPaidItemChargesAndRecords() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS"))
        assertEquals("LOGS", warp.block)
        assertEquals(1, pay.charged.size)
        assertEquals("OAK_LOG", pay.charged[0].item)
        assertTrue(pay.refunded.isEmpty())
        assertEquals(pay.charged[0], PaidCosts.decode(warp.skinPaidCost))
    }

    @Test
    fun paidToFreeRefundsStoredAndClears() {
        val stored = PaymentCost(CostType.ITEM, "OAK_LOG", null, 3.0)
        val (warp, pay, action) = fixture("LOGS", PaidCosts.encode(stored))
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertEquals(listOf(stored), pay.refunded)
        assertTrue(pay.charged.isEmpty())
        assertNull(warp.skinPaidCost)
    }

    @Test
    fun cannotAffordChangesNothing() {
        val (warp, pay, action) = fixture("FREEONE", affordable = false)
        val r = action.execute(player, warp.id, "LOGS")
        assertTrue(r is UpdateWarpSkinResult.CannotAfford)
        assertEquals("FREEONE", warp.block)
        assertNull(warp.skinPaidCost)
        assertTrue(pay.refunded.isEmpty())
    }

    @Test
    fun selfSwapRefundsOldOwnBlockWhenNothingRecorded() {
        val (warp, pay, action) = fixture("SELFA")
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFB", viaSlab = true))
        assertEquals("SELFB", pay.charged.single().item)
        assertEquals("SELFA", pay.refunded.single().item)
        assertEquals(1, pay.refunded.single().wholeAmount)
        // swapping back refunds the recorded block
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFA", viaSlab = true))
        assertEquals("SELFB", pay.refunded.last().item)
    }

    @Test
    fun menuOnlySkinCannotUseSlab() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.MenuOnly, action.execute(player, warp.id, "LOGS", viaSlab = true))
        assertTrue(pay.charged.isEmpty())
        assertEquals("FREEONE", warp.block)
    }

    @Test
    fun creativeIsFreeBothWays() {
        val stored = PaidCosts.encode(PaymentCost(CostType.ITEM, "OAK_LOG", null, 3.0))
        val (warp, pay, action) = fixture("LOGS", stored)
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LEVELS", free = true))
        assertTrue(pay.charged.isEmpty() && pay.refunded.isEmpty() && pay.pointsCharged.isEmpty())
        assertNull(warp.skinPaidCost)
    }

    @Test
    fun xpLevelsRecordPointsTaken() {
        val (warp, pay, action) = fixture("FREEONE")
        action.execute(player, warp.id, "LEVELS")
        assertEquals(20, PaidCosts.decode(warp.skinPaidCost)!!.xpPoints)
        assertEquals(CostType.XP, pay.charged.single().type)
    }

    @Test
    fun xpPointsUseTheirOwnChargeAndRefundAsPoints() {
        val (warp, pay, action) = fixture("FREEONE")
        action.execute(player, warp.id, "POINTS")
        assertEquals(listOf(30), pay.pointsCharged)
        assertTrue(pay.charged.isEmpty())
        assertEquals(30, PaidCosts.decode(warp.skinPaidCost)!!.xpPoints)
        action.execute(player, warp.id, "FREEONE")
        assertEquals(30, pay.refunded.single().xpPoints)
    }

    @Test
    fun unchangedAndInvalidSkins() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.Unchanged, action.execute(player, warp.id, "FREEONE"))
        assertEquals(UpdateWarpSkinResult.SkinNotValid, action.execute(player, warp.id, "NOPE"))
        assertEquals(UpdateWarpSkinResult.WarpNotFound, action.execute(player, UUID.randomUUID(), "LOGS"))
        assertTrue(pay.charged.isEmpty() && pay.refunded.isEmpty())
    }

    @Test
    fun paidSkinAppliedInCreativeRefundsNothingWhenSwappedLater() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS", free = true))
        assertNull(warp.skinPaidCost)
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertTrue(pay.charged.isEmpty() && pay.refunded.isEmpty())
    }

    // Known bug (CLAUDE.md work queue, step 2): a SELF skin applied in creative stores nothing, and a null record on a
    // SELF skin is read as "the player paid one of its block", so a later survival swap hands out a free block.
    // Remove @Ignore once creative changes record an explicit "nothing paid" marker.
    @Ignore("known bug: creative-applied SELF skin is refunded as if paid for")
    @Test
    fun creativeSelfSkinGivesNoRefundWhenSwappedLater() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFA", free = true))
        assertTrue(pay.charged.isEmpty())
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFB", viaSlab = true))
        assertEquals("SELFB", pay.charged.single().item)
        assertTrue(pay.refunded.isEmpty(), "the creative skin was never paid for, so nothing may be given back: ${pay.refunded}")
    }
}
