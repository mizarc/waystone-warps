package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/** Decides whether the next waystone is free, forbidden or costs something, which gates every placement. */
class CalculateExtraWarpCostTest {
    private val player = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val attributes = TestAttributes(warpLimit = 2)
    private val config = TestConfig()
    private val action = CalculateExtraWarpCost(repo, attributes, config)

    private fun own(count: Int) = repeat(count) { repo.add(testWarp(player)) }

    @Test
    fun underTheFreeLimitIsFree() {
        own(1)
        assertEquals(ExtraWarpCostResult.Free, action.execute(player))
    }

    @Test
    fun unlimitedPermissionIsAlwaysFree() {
        attributes.warpLimit = Int.MAX_VALUE
        own(50)
        config.totalCap = 0
        assertEquals(ExtraWarpCostResult.Free, action.execute(player))
    }

    @Test
    fun otherPlayersWaystonesDoNotCount() {
        repeat(5) { repo.add(testWarp(UUID.randomUUID())) }
        assertEquals(ExtraWarpCostResult.Free, action.execute(player))
    }

    @Test
    fun atTheLimitWithExtrasTurnedOffIsNotAllowed() {
        own(2)
        config.totalCap = 0
        assertEquals(ExtraWarpCostResult.NotAllowed, action.execute(player))
    }

    @Test
    fun theTotalCapStopsPlacementEvenIfTheyCouldPay() {
        own(4)
        config.totalCap = 4
        assertEquals(ExtraWarpCostResult.NotAllowed, action.execute(player))
        config.totalCap = 5
        assertEquals(ExtraWarpCostResult.Required(PaymentCost(CostType.ITEM, "DIAMOND", null, 1.0)), action.execute(player))
    }

    @Test
    fun minusOneMeansNoCeiling() {
        own(40)
        config.totalCap = -1
        assertEquals(ExtraWarpCostResult.Required(PaymentCost(CostType.ITEM, "DIAMOND", null, 1.0)), action.execute(player))
    }

    @Test
    fun costScalesWithHowManyExtrasAlreadyOwned() {
        config.extraCostStart = 2.0
        config.extraCostIncrease = 1.0
        config.extraCostScaleEvery = 1
        config.extraCostScaleMode = ExtraCostScaleMode.ADDITIVE
        own(2) // limit 2, so this is extra number 0
        assertEquals(2.0, (action.execute(player) as ExtraWarpCostResult.Required).cost.amount)
        own(2) // now 2 extras already
        assertEquals(4.0, (action.execute(player) as ExtraWarpCostResult.Required).cost.amount)
    }

    @Test
    fun aZeroCostIsFreeNotARequiredPaymentOfNothing() {
        own(2)
        config.extraCostStart = 0.0
        assertEquals(ExtraWarpCostResult.Free, action.execute(player))
    }

    @Test
    fun costCarriesTheConfiguredItemAndOnlyANonBlankModel() {
        own(2)
        config.extraCostItem = "PAPER"
        assertEquals(null, (action.execute(player) as ExtraWarpCostResult.Required).cost.itemModel)
        config.extraCostItemModel = "mypack:token"
        val cost = (action.execute(player) as ExtraWarpCostResult.Required).cost
        assertEquals("PAPER", cost.item)
        assertEquals("mypack:token", cost.itemModel)
    }

    @Test
    fun experienceCostIsInWholeLevels() {
        own(2)
        config.extraCostType = CostType.XP
        config.extraCostStart = 2.2
        val cost = (action.execute(player) as ExtraWarpCostResult.Required).cost
        assertEquals(CostType.XP, cost.type)
        assertEquals(3.0, cost.amount)
    }
}
