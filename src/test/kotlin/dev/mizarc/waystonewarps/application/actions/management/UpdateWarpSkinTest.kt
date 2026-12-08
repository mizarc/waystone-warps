package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.TestPendingRefunds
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateWarpSkinTest {
    private class FakePayments(var affordable: Boolean = true) : PaymentService {
        val offline = mutableSetOf<UUID>()
        val refundedTo = mutableListOf<UUID>()
        val charged = mutableListOf<PaymentCost>()
        val refunded = mutableListOf<PaymentCost>()
        val pointsCharged = mutableListOf<Int>()
        override fun canAfford(playerId: UUID, cost: PaymentCost) = affordable
        override fun charge(playerId: UUID, cost: PaymentCost): Boolean { if (!affordable) return false; charged += cost; return true }
        override fun canAffordXpPoints(playerId: UUID, points: Int) = affordable
        override fun chargeXpPoints(playerId: UUID, points: Int): Boolean { if (!affordable) return false; pointsCharged += points; return true }
        override fun isOnline(playerId: UUID) = playerId !in offline
        override fun refund(playerId: UUID, cost: PaymentCost) { refunded += cost; refundedTo += playerId }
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

    private fun fixtureWithQueue(block: String): Triple<Warp, FakePayments, Pair<UpdateWarpSkin, TestPendingRefunds>> {
        val warp = Warp(UUID.randomUUID(), player, Position3D(0, 0, 0), "w", block)
        val pay = FakePayments()
        val queue = TestPendingRefunds()
        return Triple(warp, pay, UpdateWarpSkin(FakeRepo(warp), FakeBuilder(), source, pay, FakeEvents(), queue) to queue)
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
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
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
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertTrue(pay.charged.isEmpty() && pay.refunded.isEmpty())
    }

    // A SELF skin applied in creative used to store nothing, which a later survival swap read as "one block was paid".
    @Test
    fun creativeSelfSkinGivesNoRefundWhenSwappedLater() {
        val (warp, pay, action) = fixture("FREEONE")
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFA", free = true))
        assertTrue(pay.charged.isEmpty())
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFB", viaSlab = true))
        assertEquals("SELFB", pay.charged.single().item)
        assertTrue(pay.refunded.isEmpty(), "the creative skin was never paid for, so nothing may be given back: ${pay.refunded}")
    }

    @Test
    fun theRefundGoesToWhoPaidNotToWhoChangesTheSkin() {
        val (warp, pay, action) = fixture("FREEONE")
        action.execute(player, warp.id, "LOGS")
        val coOwner = UUID.randomUUID()
        assertEquals(UpdateWarpSkinResult.Success, action.execute(coOwner, warp.id, "FREEONE"))
        assertEquals(listOf(player), pay.refundedTo, "the owner paid for the logs, so the owner gets them back")
    }

    @Test
    fun anOfflinePayerIsPaidOnTheirNextJoin() {
        val (warp, pay, action) = fixtureWithQueue("FREEONE")
        action.first.execute(player, warp.id, "LOGS")
        pay.offline += player
        action.first.execute(UUID.randomUUID(), warp.id, "FREEONE")
        assertTrue(pay.refunded.isEmpty(), "nothing is handed to the player who changed the skin")
        assertEquals(3, action.second.waiting.getValue(player).single().wholeAmount)
    }

    @Test
    fun anOfflinePayerWithNoQueueFallsBackToTheChanger() {
        val (warp, pay, action) = fixture("FREEONE")
        action.execute(player, warp.id, "LOGS")
        pay.offline += player
        val changer = UUID.randomUUID()
        action.execute(changer, warp.id, "FREEONE")
        assertEquals(listOf(changer), pay.refundedTo)
    }

    @Test
    fun aRecordWithNoPayerRefundsTheChangerLikeBefore() {
        val stored = PaidCosts.encode(PaymentCost(CostType.ITEM, "OAK_LOG", null, 3.0))
        val (warp, pay, action) = fixture("LOGS", stored)
        val changer = UUID.randomUUID()
        action.execute(changer, warp.id, "FREEONE")
        assertEquals(listOf(changer), pay.refundedTo)
    }

    @Test
    fun theCreativeMarkerIsReplacedByARealRecordWhenPaidLater() {
        val (warp, pay, action) = fixture("FREEONE")
        action.execute(player, warp.id, "SELFA", free = true)
        action.execute(player, warp.id, "LOGS")
        assertEquals(3.0, PaidCosts.decode(warp.skinPaidCost)!!.amount)
        assertTrue(pay.refunded.isEmpty())
        action.execute(player, warp.id, "FREEONE")
        assertEquals("OAK_LOG", pay.refunded.single().item)
    }

    // ----- skins_global_price -----

    private class ToggleSource(private val base: SkinCatalog) : SkinCatalogSource {
        /** null = the option is off; FREE or a real price = `skins_global_price` is on with it. */
        var price: SkinCost? = null
        override val catalog: SkinCatalog get() = price?.let { base.withCost(it) } ?: base
        override val baseCatalog: SkinCatalog get() = base
    }

    private val diamonds = SkinCost(SkinCostType.ITEM, "minecraft:diamond", 2.0)

    private fun toggled(block: String, paid: String? = null): Triple<Warp, FakePayments, Pair<UpdateWarpSkin, ToggleSource>> {
        val warp = Warp(UUID.randomUUID(), player, Position3D(0, 0, 0), "w", block)
        warp.skinPaidCost = paid
        val pay = FakePayments()
        val source = ToggleSource(catalog)
        return Triple(warp, pay, UpdateWarpSkin(FakeRepo(warp), FakeBuilder(), source, pay, FakeEvents()) to source)
    }

    @Test
    fun allFreeChargesNothingForAPricedSkinAndRecordsThatNothingWasPaid() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = SkinCost.FREE
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS"))
        assertEquals("LOGS", warp.block)
        assertTrue(pay.charged.isEmpty() && pay.pointsCharged.isEmpty())
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost)
    }

    @Test
    fun aSkinPaidForBeforeAllFreeIsStillRefundedWhenChangedWhileItIsOn() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        action.execute(player, warp.id, "LOGS") // really paid: 3 logs
        val paid = pay.charged.single()
        source.price = SkinCost.FREE
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertEquals(listOf(paid), pay.refunded)
        assertEquals(1, pay.charged.size)
    }

    @Test
    fun aSkinMadeFreeByTheOptionIsNeverRefundedEvenAfterItIsSwitchedOff() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = SkinCost.FREE
        action.execute(player, warp.id, "LOGS") // priced, but free now: nothing paid
        source.price = null
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertTrue(pay.refunded.isEmpty())
        assertTrue(pay.charged.isEmpty())
    }

    @Test
    fun aSelfSkinMadeFreeByTheOptionIsNotRefundedAsAnUnrecordedSkin() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = SkinCost.FREE
        action.execute(player, warp.id, "SELFA", viaSlab = true) // nothing recorded would refund a block; NOTHING must not
        source.price = null
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "SELFB", viaSlab = true))
        assertEquals("SELFB", pay.charged.single().item)
        assertTrue(pay.refunded.isEmpty())
    }

    @Test
    fun pricesAreBackWhenTheOptionIsSwitchedOff() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = diamonds
        source.price = null
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS"))
        assertEquals("OAK_LOG", pay.charged.single().item)
        assertEquals(3.0, PaidCosts.decode(warp.skinPaidCost)!!.amount)
    }

    @Test
    fun anUnrecordedSelfSkinStillRefundsItsOwnBlockWhileTheOptionIsOn() {
        val (warp, pay, pair) = toggled("SELFA") // nothing recorded: the original swap refund
        val (action, source) = pair
        source.price = SkinCost.FREE
        action.execute(player, warp.id, "FREEONE")
        assertEquals("SELFA", pay.refunded.single().item)
        assertTrue(pay.charged.isEmpty())
    }

    @Test
    fun allFreeLetsAMenuOnlySkinBeAppliedFromTheSlab() {
        val (warp, _, pair) = toggled("FREEONE")
        val (action, source) = pair
        assertEquals(UpdateWarpSkinResult.MenuOnly, action.execute(player, warp.id, "LOGS", viaSlab = true))
        source.price = SkinCost.FREE
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS", viaSlab = true))
    }

    @Test
    fun theAllPriceIsChargedInsteadOfThePackCostAndRecorded() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = diamonds
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "LOGS")) // pack says 3 logs
        val charged = pay.charged.single()
        assertEquals("DIAMOND", charged.item)
        assertEquals(2.0, charged.amount)
        assertEquals(2.0, PaidCosts.decode(warp.skinPaidCost)!!.amount)
        assertEquals("LOGS", warp.block)
    }

    @Test
    fun theAllPriceAlsoAppliesToAPackFreeSkinAndASelfSkin() {
        val (warp, pay, pair) = toggled("LOGS")
        val (action, source) = pair
        source.price = diamonds
        action.execute(player, warp.id, "FREEONE")
        action.execute(player, warp.id, "SELFA")
        assertEquals(listOf("DIAMOND", "DIAMOND"), pay.charged.map { it.item })
        // The first change paid 2 diamonds; changing again gives exactly those back
        assertEquals(listOf("DIAMOND"), pay.refunded.map { it.item })
        assertEquals(2.0, pay.refunded.single().amount)
    }

    @Test
    fun whatWasPaidAtTheAllPriceIsRefundedAfterTheOptionIsSwitchedOff() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = diamonds
        action.execute(player, warp.id, "SELFA")
        source.price = null
        assertEquals(UpdateWarpSkinResult.Success, action.execute(player, warp.id, "FREEONE"))
        assertEquals(2.0, pay.refunded.single().amount)
        assertEquals("DIAMOND", pay.refunded.single().item)
        assertEquals(1, pay.charged.size)
    }

    @Test
    fun anAllPriceThePlayerCannotAffordChangesNothingAndNamesThePrice() {
        val (warp, pay, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = diamonds
        pay.affordable = false
        val result = action.execute(player, warp.id, "LOGS")
        assertTrue(result is UpdateWarpSkinResult.CannotAfford && result.cost == diamonds)
        assertEquals("FREEONE", warp.block)
        assertTrue(pay.refunded.isEmpty())
    }

    @Test
    fun aRealAllPriceMakesEverySkinMenuOnly() {
        val (warp, _, pair) = toggled("FREEONE")
        val (action, source) = pair
        source.price = diamonds
        assertEquals(UpdateWarpSkinResult.MenuOnly, action.execute(player, warp.id, "SELFA", viaSlab = true))
        assertEquals("FREEONE", warp.block)
    }
}
