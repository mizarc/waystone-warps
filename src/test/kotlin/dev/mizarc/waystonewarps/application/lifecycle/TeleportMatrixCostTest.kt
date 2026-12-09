package dev.mizarc.waystonewarps.application.lifecycle

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.TeleportCostSettings
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a teleport costs and when it is charged, driven through the real TeleportPlayer and the rules it relies on. */
class TeleportMatrixCostTest {
    private val rig = TeleportRig()
    private fun item(amount: Double = 3.0, scaling: Boolean = false) =
        TeleportCostSettings(true, CostType.ITEM, "DIAMOND", "", amount, scaling, 1, 9, 100.0)

    @Test
    fun anItemCostIsChargedOnceAfterTheMoveInTheSameWorld() {
        rig.defaultCost = item()
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertEquals(listOf(PaymentCost(CostType.ITEM, "DIAMOND", null, 3.0)), rig.payments.charged)
        assertEquals(1, rig.moved.size)
    }

    @Test
    fun crossWorldWithoutDistanceScalingCostsTheBaseAmount() {
        rig.defaultCost = item()
        assertEquals("success", rig.go(rig.warp(rig.nether)))
        assertEquals(3.0, rig.payments.charged.single().amount)
    }

    @Test
    fun anExperienceCostIsChargedAsExperience() {
        rig.defaultCost = TeleportCostSettings(true, CostType.XP, "", "", 4.0, false, 1, 1, 100.0)
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertEquals(CostType.XP, rig.payments.charged.single().type)
    }

    @Test
    fun aMoneyCostIsChargedAsMoney() {
        rig.defaultCost = TeleportCostSettings(true, CostType.MONEY, "", "", 12.5, false, 1, 1, 100.0)
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertEquals(PaymentCost(CostType.MONEY, "", null, 12.5), rig.payments.charged.single())
    }

    @Test
    fun withTheCostSwitchedOffNothingIsCharged() {
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.payments.charged.isEmpty())
    }

    @Test
    fun theDestinationWorldsOwnSettingsOverrideTheDefaultsAndOnlyForThatWorld() {
        rig.defaultCost = item()
        rig.worldCost[rig.nether] = TeleportCostSettings(true, CostType.XP, "", "", 7.0, false, 1, 1, 100.0)
        assertEquals("success", rig.go(rig.warp(rig.nether)))
        assertEquals(PaymentCost(CostType.XP, "", null, 7.0), rig.payments.charged.single())
        rig.now += 1000
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertEquals(CostType.ITEM, rig.payments.charged.last().type)
    }

    @Test
    fun distanceScalingGrowsWithTheSquareRootAndStopsAtTheMaximum() {
        rig.defaultCost = item(scaling = true)
        val prices = listOf(0, 25, 400).map { rig.amount(rig.warp(rig.overworld, x = it)) }
        assertEquals(listOf(1.0, 5.0, 9.0), prices)
    }

    @Test
    fun distanceScalingChargesTheMaximumAcrossWorlds() {
        rig.defaultCost = item(scaling = true)
        assertEquals(9.0, rig.amount(rig.warp(rig.nether, x = 1)))
    }

    @Test
    fun withoutEnoughFundsNothingMovesAndNothingIsCharged() {
        rig.defaultCost = item()
        rig.payments.affordable = false
        assertEquals("insufficientFunds", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.moved.isEmpty() && rig.payments.charged.isEmpty())
        assertEquals(0L, rig.lastTeleport)
    }

    @Test
    fun theBypassPermissionSkipsTheChargeButStillMoves() {
        rig.defaultCost = item()
        rig.bypassCost = true
        rig.payments.affordable = false
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.payments.charged.isEmpty())
        assertEquals(1, rig.moved.size)
    }
}
