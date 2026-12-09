package dev.mizarc.waystonewarps.application.lifecycle

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestPlayerFx
import dev.mizarc.waystonewarps.application.TestTeleportation
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.teleport.LeashedSelection
import dev.mizarc.waystonewarps.application.actions.teleport.MountTransport
import dev.mizarc.waystonewarps.application.actions.teleport.PetSelection
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayerImmediately
import dev.mizarc.waystonewarps.application.services.TeleportCostSettings
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.playerstate.PlayerStateRepositoryMemory
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The refusals (cooldown, event, world, region), the timer, and which companions travel. */
class TeleportMatrixTest {
    private val rig = TeleportRig()
    private val priced = TeleportCostSettings(true, CostType.ITEM, "DIAMOND", "", 3.0, false, 1, 1, 100.0)

    @Test
    fun aRunningCooldownRefusesBeforeAnyChargeAndAnExpiredOneLetsItThrough() {
        rig.defaultCost = priced
        rig.cooldown = 30
        rig.lastTeleport = rig.now - 10_000
        assertEquals("cooldown", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.payments.charged.isEmpty() && rig.moved.isEmpty())
        rig.now += 21_000
        assertEquals("success", rig.go(rig.warp(rig.overworld)))
        assertEquals(1, rig.payments.charged.size)
    }

    @Test
    fun aTeleportAnotherPluginCancelsChargesNothingAndStartsNoCooldown() {
        rig.defaultCost = priced
        rig.eventCancelled = true
        assertEquals("failure", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.payments.charged.isEmpty() && rig.moved.isEmpty())
        assertEquals(0L, rig.lastTeleport)
    }

    @Test
    fun aDisabledDestinationWorldReadsAsWorldNotFoundWithoutCharging() {
        rig.defaultCost = priced
        rig.disabled = setOf(rig.nether)
        assertEquals("worldNotFound", rig.go(rig.warp(rig.nether)))
        assertTrue(rig.payments.charged.isEmpty() && rig.moved.isEmpty())
    }

    @Test
    fun aRegionThatDeniesUseReadsAsPermissionDeniedWithoutCharging() {
        rig.defaultCost = priced
        rig.regionOk = false
        assertEquals("permissionDenied", rig.go(rig.warp(rig.overworld)))
        assertTrue(rig.payments.charged.isEmpty() && rig.moved.isEmpty())
    }

    @Test
    fun anotherWorldWithoutTheInterworldPermissionIsRefusedBeforeCost() {
        rig.defaultCost = priced
        rig.canInterworld = false
        assertEquals("interworldPermissionDenied", rig.go(rig.warp(rig.nether)))
        assertTrue(rig.payments.charged.isEmpty())
    }

    @Test
    fun aTimerSchedulesTheTeleportAndMovesNobodyUntilItFires() {
        val tp = TestTeleportation()
        val attributes = TestAttributes().also { it.teleportTimer = 3 }
        val fx = TestPlayerFx()
        val log = mutableListOf<String>()
        TeleportPlayer(tp, attributes, fx, fx, TestDiscoveries(), TestWorldEffects(), TeleportPlayerImmediately(tp),
            PlayerStateRepositoryMemory()).execute(
            UUID.randomUUID(), testWarp(UUID.randomUUID()),
            onSuccess = { log += "success" }, onPending = { log += "pending" }, onInsufficientFunds = {}, onCanceled = {},
            onWorldNotFound = {}, onLocked = {}, onFailure = {}, onPermissionDenied = {},
            onInterworldPermissionDenied = {}, onCooldown = {}
        )
        assertEquals(3, tp.delaySeconds)
        assertTrue(tp.teleported.isEmpty() && log.isEmpty())
        tp.onPending()
        tp.onSuccess()
        assertEquals(listOf("pending", "success"), log)
        assertTrue("startCountdown" in fx.calls && "cancelCountdown" in fx.calls)
    }

    private fun pet(distance: Double, tamed: Boolean = true, mine: Boolean = true, sitting: Boolean = false,
                    mount: Boolean = false, busy: Boolean = false) =
        PetSelection.Candidate(UUID.randomUUID(), distance, tamed, mine, sitting, mount, busy)

    @Test
    fun onlyTamedStandingNearPetsOfThePlayerComeNearestFirstUpToTheLimit() {
        val a = pet(5.0); val b = pet(2.0); val c = pet(3.0)
        val left = listOf(pet(1.0, sitting = true), pet(1.0, mine = false), pet(1.0, tamed = false),
            pet(1.0, mount = true), pet(1.0, busy = true), pet(50.0))
        assertEquals(listOf(b.id, c.id, a.id), PetSelection.select(listOf(a, b, c) + left, 10.0, 5))
        assertEquals(listOf(b.id), PetSelection.select(listOf(a, b, c), 10.0, 1))
        assertTrue(PetSelection.select(listOf(a), 10.0, 0).isEmpty() && PetSelection.select(listOf(a), 0.0, 5).isEmpty())
    }

    @Test
    fun onlyFreeMobsOnThePlayersOwnLeadComeAndNeverMoreThanTheCap() {
        val near = LeashedSelection.Candidate(UUID.randomUUID(), 2.0, true, false)
        val far = LeashedSelection.Candidate(UUID.randomUUID(), 6.0, true, false)
        val post = LeashedSelection.Candidate(UUID.randomUUID(), 1.0, false, false)
        val busy = LeashedSelection.Candidate(UUID.randomUUID(), 1.0, true, true)
        assertEquals(listOf(near.id, far.id), LeashedSelection.select(listOf(far, post, busy, near)))
        val crowd = (1..30).map { LeashedSelection.Candidate(UUID.randomUUID(), it.toDouble(), true, false) }
        assertEquals(LeashedSelection.MAX, LeashedSelection.select(crowd).size)
    }

    @Test
    fun aMountComesOnlyWhenAliveAloneAndSmallEnoughToLand() {
        assertTrue(MountTransport.mayCarry(0, 1.4, 1.6, true))
        assertFalse(MountTransport.mayCarry(1, 1.4, 1.6, true))
        assertFalse(MountTransport.mayCarry(0, 1.4, 1.6, false))
        assertFalse(MountTransport.mayCarry(0, 2.5, 1.6, true))
        assertFalse(MountTransport.mayCarry(0, 1.4, 4.0, true))
        assertEquals(2, MountTransport.headroom(0.5))
        assertEquals(3, MountTransport.headroom(1.6))
    }
}
