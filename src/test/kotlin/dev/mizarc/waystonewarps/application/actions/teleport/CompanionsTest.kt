package dev.mizarc.waystonewarps.application.actions.teleport

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which leashed mobs and which mount travel with a player through a waystone. */
class CompanionsTest {
    private fun leashed(distance: Double = 3.0, mine: Boolean = true, busy: Boolean = false) =
        LeashedSelection.Candidate(UUID.randomUUID(), distance, mine, busy)

    @Test
    fun mobsOnThePlayersLeadComeAlongNearestFirst() {
        val far = leashed(distance = 6.0)
        val near = leashed(distance = 1.0)
        assertEquals(listOf(near.id, far.id), LeashedSelection.select(listOf(far, near)))
    }

    @Test
    fun mobsOnAFencePostOrSomeoneElsesLeadAndBusyMobsStayBehind() {
        val staying = listOf(leashed(mine = false), leashed(busy = true))
        assertTrue(LeashedSelection.select(staying).isEmpty())
    }

    @Test
    fun noMoreThanTheLimitComeAndZeroTakesNone() {
        val many = List(LeashedSelection.MAX + 5) { leashed(distance = it.toDouble()) }
        assertEquals(LeashedSelection.MAX, LeashedSelection.select(many).size)
        assertEquals(2, LeashedSelection.select(many, max = 2).size)
        assertTrue(LeashedSelection.select(many, max = 0).isEmpty())
    }

    @Test
    fun aHorseSizedMountAloneWithItsRiderComesAlong() {
        assertTrue(MountTransport.mayCarry(otherPassengers = 0, width = 1.4, height = 1.6, isAlive = true))
        assertTrue(MountTransport.mayCarry(otherPassengers = 0, width = 1.7, height = 2.375, isAlive = true)) // camel
    }

    @Test
    fun aMountWithASecondRiderATooWideOneOrADeadOneStaysBehind() {
        assertFalse(MountTransport.mayCarry(otherPassengers = 1, width = 1.4, height = 1.6, isAlive = true))
        assertFalse(MountTransport.mayCarry(otherPassengers = 0, width = 4.0, height = 4.0, isAlive = true))
        assertFalse(MountTransport.mayCarry(otherPassengers = 0, width = 1.4, height = 1.6, isAlive = false))
    }

    @Test
    fun aMountAndItsRiderGetTheHeadroomTheyNeed() {
        assertEquals(3, MountTransport.headroom(0.9))    // pig
        assertEquals(3, MountTransport.headroom(1.6))    // horse
        assertEquals(4, MountTransport.headroom(2.375))  // camel
        assertEquals(2, MountTransport.headroom(0.0))    // never less than the player's own two blocks
    }

    @Test
    fun aMountTooTallForTheLandingColumnStaysBehind() {
        assertFalse(MountTransport.mayCarry(otherPassengers = 0, width = 1.0, height = 4.0, isAlive = true))
    }

    @Test
    fun arrivingMobsGetTheSameProtectionAsThePlayer() {
        // The player's own effect in TeleportationServiceBukkit is resistance level 5 for 200 ticks
        assertEquals(200, ArrivalProtection.TICKS)
        assertEquals(4, ArrivalProtection.AMPLIFIER)
    }
}
