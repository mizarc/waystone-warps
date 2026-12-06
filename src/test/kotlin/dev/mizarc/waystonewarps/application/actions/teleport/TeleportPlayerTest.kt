package dev.mizarc.waystonewarps.application.actions.teleport

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestPlayerFx
import dev.mizarc.waystonewarps.application.TestTeleportation
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.TeleportResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.playerstate.PlayerState
import dev.mizarc.waystonewarps.infrastructure.persistence.playerstate.PlayerStateRepositoryMemory
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The teleport outcome routing: every result must reach exactly one callback, and the side effects must match. */
class TeleportPlayerTest {
    private val player = UUID.randomUUID()
    private val teleportation = TestTeleportation()
    private val attributes = TestAttributes()
    private val fx = TestPlayerFx()
    private val discoveries = TestDiscoveries()
    private val effects = TestWorldEffects()
    private val states = PlayerStateRepositoryMemory()
    private val action = TeleportPlayer(
        teleportation, attributes, fx, fx, discoveries, effects, TeleportPlayerImmediately(teleportation), states
    )
    private val warp = testWarp(UUID.randomUUID())
    private val log = mutableListOf<String>()

    private fun run() = action.execute(
        player, warp,
        onSuccess = { log += "success" }, onPending = { log += "pending" },
        onInsufficientFunds = { log += "insufficientFunds" }, onCanceled = { log += "canceled" },
        onWorldNotFound = { log += "worldNotFound" }, onLocked = { log += "locked" }, onFailure = { log += "failure" },
        onPermissionDenied = { log += "permissionDenied" },
        onInterworldPermissionDenied = { log += "interworldPermissionDenied" },
        onCooldown = { log += "cooldown:$it" }
    )

    private fun discovered(): Discovery = Discovery(warp.id, player, Instant.EPOCH).also { discoveries.add(it) }

    @Test
    fun everyInstantResultReachesExactlyOneCallback() {
        val expected = mapOf(
            TeleportResult.SUCCESS to "success", TeleportResult.INSUFFICIENT_FUNDS to "insufficientFunds",
            TeleportResult.WORLD_NOT_FOUND to "worldNotFound", TeleportResult.LOCKED to "locked",
            TeleportResult.FAILED to "failure", TeleportResult.PERMISSION_DENIED to "permissionDenied",
            TeleportResult.INTERWORLD_PERMISSION_DENIED to "interworldPermissionDenied",
            TeleportResult.ON_COOLDOWN to "cooldown:0"
        )
        // A new TeleportResult must be given a row here, so it cannot be added without deciding what it does.
        assertEquals(TeleportResult.values().toSet(), expected.keys)
        for ((result, callback) in expected) {
            log.clear()
            teleportation.result = result
            run()
            assertEquals(listOf(callback), log, "result $result")
        }
    }

    @Test
    fun instantSuccessRecordsTheVisitAndPublishesTheEvent() {
        val discovery = discovered()
        run()
        assertTrue(discovery.lastVisitedTime.isAfter(Instant.EPOCH))
        assertTrue("warpTeleported" in effects.calls)
        assertTrue("post" in fx.calls)
        assertEquals(listOf(warp), teleportation.teleported)
    }

    @Test
    fun instantSuccessWithoutADiscoveryStillSucceeds() {
        run()  // e.g. a global waystone the player never discovered
        assertEquals(listOf("success"), log)
        assertTrue("warpTeleported" in effects.calls)
        assertTrue("post" in fx.calls, "the arrival particles play even when there is no discovery to update")
    }

    @Test
    fun aFailedTeleportRecordsNoVisitAndPublishesNothing() {
        val discovery = discovered()
        teleportation.result = TeleportResult.FAILED
        run()
        assertEquals(Instant.EPOCH, discovery.lastVisitedTime)
        assertTrue(effects.calls.isEmpty() && fx.calls.isEmpty())
    }

    @Test
    fun cooldownReportsTheSecondsLeft() {
        attributes.teleportCooldown = 60
        states.add(PlayerState(player).also { it.lastTeleportTime = System.currentTimeMillis() - 10_000 })
        teleportation.result = TeleportResult.ON_COOLDOWN
        run()
        val seconds = log.single().removePrefix("cooldown:").toInt()
        assertTrue(seconds in 50..51, "about 50 seconds left, got $seconds")
    }

    @Test
    fun cooldownWithNoPreviousTeleportReportsZeroAndCreatesTheState() {
        attributes.teleportCooldown = 60
        teleportation.result = TeleportResult.ON_COOLDOWN
        run()
        assertEquals(listOf("cooldown:0"), log)
        assertNotNull(states.getById(player))
    }

    @Test
    fun aTimerDelaysTheTeleportInsteadOfDoingItNow() {
        attributes.teleportTimer = 30
        run()
        assertEquals(30, teleportation.delaySeconds)
        assertTrue(teleportation.teleported.isEmpty())
        assertTrue(log.isEmpty())
    }

    @Test
    fun pendingStartsTheEffectsAndTheCountdown() {
        attributes.teleportTimer = 5
        run()
        teleportation.onPending()
        assertEquals(listOf("pending"), log)
        assertEquals(listOf("pre", "startCountdown"), fx.calls)
    }

    @Test
    fun delayedSuccessFinishesTheEffectsAndRecordsTheVisit() {
        attributes.teleportTimer = 5
        val discovery = discovered()
        run()
        teleportation.onSuccess()
        assertEquals(listOf("success"), log)
        assertTrue(discovery.lastVisitedTime.isAfter(Instant.EPOCH))
        assertTrue("warpTeleported" in effects.calls)
        assertEquals(listOf("removeParticles", "post", "cancelCountdown"), fx.calls)
    }

    @Test
    fun everyDelayedFailureStopsTheEffectsAndReportsOnce() {
        attributes.teleportTimer = 5
        run()
        assertEquals(7, teleportation.failures.size)
        for ((name, fire) in teleportation.failures) {
            log.clear(); fx.calls.clear()
            fire()
            assertEquals(listOf(name), log, name)
            assertEquals(listOf("removeParticles", "cancelCountdown"), fx.calls, "$name must clean up")
        }
        log.clear(); fx.calls.clear()
        teleportation.onCooldown(7)
        assertEquals(listOf("cooldown:7"), log)
        assertEquals(listOf("removeParticles", "cancelCountdown"), fx.calls)
    }
}
