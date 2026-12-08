package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Placing a waystone touches the database, the world, and the player's items/XP/money. These tests pin the order of
 * those steps and, above all, that a failure halfway never leaves a charged player without a waystone.
 */
class CreateWarpTest {
    private val player = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val effects = TestWorldEffects()
    private val payments = TestPayments()
    private val config = TestConfig()
    private val attributes = TestAttributes(warpLimit = 1)
    private var defaultGroup: UUID? = null
    private val action = CreateWarp(
        repo, effects, discoveries, effects, effects, effects,
        CalculateExtraWarpCost(repo, attributes, config), payments, { "LODESTONE" }, { defaultGroup },
        isWorldDisabled = { it in disabledWorlds },
        regionAllows = { _, _, _ -> regionOk }
    )
    private var disabledWorlds: Set<UUID> = emptySet()
    private var regionOk = true

    @Test
    fun aDisabledWorldRefusesCreationBeforeAnythingIsChargedOrBuilt() {
        alreadyAtLimit()
        disabledWorlds = setOf(world)
        assertEquals(CreateWarpResult.WorldDisabled, create())
        assertEquals(1, repo.warps.size)
        assertTrue(effects.calls.isEmpty() && payments.charged.isEmpty())
    }

    @Test
    fun aRegionThatForbidsCreationRefusesBeforeAnythingIsChargedOrBuilt() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        regionOk = false
        assertEquals(CreateWarpResult.RegionDenied, create())
        assertEquals(1, repo.warps.size)
        assertTrue(effects.calls.isEmpty() && payments.charged.isEmpty())
    }

    private fun create(name: String = "Home", payment: CreateWarp.ItemPayment = CreateWarp.ItemPayment.MENU_REQUIRED,
                       icon: String? = null) =
        action.execute(player, name, Position3D(1, 2, 3), world, "STONE", icon, itemPayment = payment)

    /** Own one waystone so the next one is an extra (limit is 1). */
    private fun alreadyAtLimit() { repo.add(testWarp(player, "First")) }

    @Test
    fun freeWaystoneIsCreatedFullyAndChargesNothing() {
        val result = create() as CreateWarpResult.Success
        val warp = result.warp
        assertEquals(warp, repo.getById(warp.id))
        assertNull(warp.paidCost)
        assertEquals(1, discoveries.getByWarp(warp.id).size)
        assertEquals(listOf("spawnStructure", "spawnParticles", "spawnHologram", "warpCreated"), effects.calls)
        assertTrue(payments.charged.isEmpty() && payments.refunded.isEmpty())
        assertEquals("LODESTONE", warp.icon)
    }

    @Test
    fun givenIconAndDefaultGroupAreApplied() {
        val group = UUID.randomUUID()
        defaultGroup = group
        val warp = (create(icon = "DIAMOND") as CreateWarpResult.Success).warp
        assertEquals("DIAMOND", warp.icon)
        assertEquals(group, warp.groupId)
    }

    @Test
    fun blankNameCreatesAndChargesNothing() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        assertEquals(CreateWarpResult.NameCannotBeBlank, create("   "))
        assertEquals(CreateWarpResult.NameCannotBeBlank, create("&7&l "))
        assertEquals(1, repo.warps.size)
        assertTrue(payments.charged.isEmpty())
    }

    @Test
    fun duplicateNameCreatesAndChargesNothing() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        assertEquals(CreateWarpResult.NameAlreadyExists, create("First"))
        assertEquals(1, repo.warps.size)
        assertTrue(payments.charged.isEmpty())
    }

    @Test
    fun limitReachedWithExtrasOffIsRejectedBeforeAnythingElse() {
        alreadyAtLimit()
        config.totalCap = 0
        assertEquals(CreateWarpResult.LimitExceeded, create())
        assertEquals(1, repo.warps.size)
        assertTrue(effects.calls.isEmpty() && payments.charged.isEmpty())
    }

    @Test
    fun itemCostWithoutHandedOverItemsAsksForPaymentAndCreatesNothing() {
        alreadyAtLimit()
        val result = create(payment = CreateWarp.ItemPayment.MENU_REQUIRED)
        assertEquals(CreateWarpResult.PaymentRequired(PaymentCost(CostType.ITEM, "DIAMOND", null, 1.0)), result)
        assertEquals(1, repo.warps.size)
        assertTrue(effects.calls.isEmpty() && payments.charged.isEmpty())
    }

    @Test
    fun moneyCostIsChargedOnceAndRecordedForTheRefund() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        config.extraCostStart = 12.5
        val warp = (create() as CreateWarpResult.Success).warp
        assertEquals(1, payments.charged.size)
        assertEquals(12.5, payments.charged.single().amount)
        assertEquals(payments.charged.single(), PaidCosts.decode(warp.paidCost))
    }

    @Test
    fun experienceCostRecordsThePointsMeasuredBeforeTheLevelsWereTaken() {
        alreadyAtLimit()
        config.extraCostType = CostType.XP
        config.extraCostStart = 3.0
        val warp = (create() as CreateWarpResult.Success).warp
        assertEquals(30, PaidCosts.decode(warp.paidCost)!!.xpPoints) // TestPayments: 10 points per level
    }

    @Test
    fun itemsTheCallerAlreadyCollectedAreNotTakenAgain() {
        alreadyAtLimit()
        val warp = (create(payment = CreateWarp.ItemPayment.ALREADY_COLLECTED) as CreateWarpResult.Success).warp
        assertTrue(payments.charged.isEmpty())
        assertEquals("DIAMOND", PaidCosts.decode(warp.paidCost)!!.item) // still recorded, so removal refunds it
    }

    @Test
    fun itemsCanBeTakenStraightFromTheInventory() {
        alreadyAtLimit()
        create(payment = CreateWarp.ItemPayment.FROM_INVENTORY)
        assertEquals(1, payments.charged.size)
    }

    @Test
    fun cannotAffordChargesAndCreatesNothing() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        payments.affordable = false
        assertTrue(create() is CreateWarpResult.CannotAfford)
        assertEquals(1, repo.warps.size)
        assertTrue(effects.calls.isEmpty() && payments.refunded.isEmpty())
    }

    @Test
    fun failureAfterChargingUndoesEverythingAndRefundsWhatWasTaken() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        config.extraCostStart = 5.0
        effects.failOnSpawnStructure = IllegalStateException("world said no")
        val error = assertFailsWith<IllegalStateException> { create() }
        assertEquals("world said no", error.message)
        assertEquals(1, repo.warps.size, "the failed waystone must not stay in the database")
        assertTrue(discoveries.discoveries.isEmpty())
        assertEquals(listOf(payments.charged.single()), payments.refunded)
        assertTrue("revertStructure" in effects.calls && "removeHologram" in effects.calls && "removeParticles" in effects.calls)
        assertTrue("warpCreated" !in effects.calls, "no creation event for a waystone that was rolled back")
    }

    @Test
    fun failureWritingTheDatabaseRefundsButHasNoStructureToRevert() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        repo.failOnAdd = IllegalStateException("disk full")
        assertFailsWith<IllegalStateException> { create() }
        assertEquals(1, payments.refunded.size)
        assertTrue("revertStructure" !in effects.calls && "spawnStructure" !in effects.calls)
    }

    @Test
    fun itemsTheCallerCollectedAreNotRefundedByTheRollback() {
        alreadyAtLimit()
        effects.failOnSpawnStructure = IllegalStateException("boom")
        assertFailsWith<IllegalStateException> { create(payment = CreateWarp.ItemPayment.ALREADY_COLLECTED) }
        assertTrue(payments.refunded.isEmpty(), "the caller owns those items; refunding here would duplicate them")
    }

    @Test
    fun aRollbackStepFailingDoesNotStopTheRefundOrHideTheRealError() {
        alreadyAtLimit()
        config.extraCostType = CostType.MONEY
        effects.failOnSpawnStructure = IllegalStateException("original")
        effects.failOnRemoveHologram = IllegalArgumentException("secondary")
        val error = assertFailsWith<IllegalStateException> { create() }
        assertEquals("original", error.message)
        assertEquals(1, payments.refunded.size)
        assertEquals(1, repo.warps.size)
    }

    @Test
    fun aWaystoneMadeInCreativeRecordsThatItsSkinWasFree() {
        val warp = (action.execute(player, "Home", Position3D(1, 2, 3), world, "STONE", creative = true)
            as CreateWarpResult.Success).warp
        assertEquals(PaidCosts.NOTHING, warp.skinPaidCost, "a later survival skin swap must not refund a block")
    }

    @Test
    fun aWaystoneMadeInSurvivalHasNoSkinRecord() {
        val warp = (create() as CreateWarpResult.Success).warp
        assertNull(warp.skinPaidCost)
    }
}
