package dev.mizarc.waystonewarps.interaction.utils

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The pause between two menu actions by the same player (rename, skin change). */
class ActionThrottleTest {
    private var now = 1_000_000L
    private val throttle = ActionThrottle { now }
    private val player = UUID.randomUUID()

    @Test
    fun theSecondTryInsideThePauseIsRefusedAndOneAfterItIsAllowed() {
        assertTrue(throttle.tryAcquire(player, "rename", 2000))
        now += 1999
        assertFalse(throttle.tryAcquire(player, "rename", 2000))
        now += 1
        assertTrue(throttle.tryAcquire(player, "rename", 2000))
    }

    @Test
    fun aRefusedTryDoesNotRestartThePause() {
        assertTrue(throttle.tryAcquire(player, "skin", 2000))
        now += 1500
        assertFalse(throttle.tryAcquire(player, "skin", 2000))
        now += 500
        assertTrue(throttle.tryAcquire(player, "skin", 2000), "the pause counts from the last allowed use")
    }

    @Test
    fun playersAndActionsHaveTheirOwnPause() {
        assertTrue(throttle.tryAcquire(player, "rename", 2000))
        assertTrue(throttle.tryAcquire(player, "skin", 2000))
        assertTrue(throttle.tryAcquire(UUID.randomUUID(), "rename", 2000))
    }

    @Test
    fun aPauseOfZeroOrLessNeverLimitsAnything() {
        repeat(5) { assertTrue(throttle.tryAcquire(player, "rename", 0)) }
        repeat(5) { assertTrue(throttle.tryAcquire(player, "rename", -5)) }
    }
}
