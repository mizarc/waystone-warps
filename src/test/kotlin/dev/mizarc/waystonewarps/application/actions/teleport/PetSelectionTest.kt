package dev.mizarc.waystonewarps.application.actions.teleport

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which pets follow a player through a waystone. */
class PetSelectionTest {
    private fun pet(
        distance: Double = 2.0, tamed: Boolean = true, mine: Boolean = true, sitting: Boolean = false,
        mount: Boolean = false, busy: Boolean = false
    ) = PetSelection.Candidate(UUID.randomUUID(), distance, tamed, mine, sitting, mount, busy)

    @Test
    fun aTameStandingPetOfThePlayerComesAlong() {
        val wolf = pet()
        assertEquals(listOf(wolf.id), PetSelection.select(listOf(wolf), 8.0, 5))
    }

    @Test
    fun wildSittingMountedBusyAndOtherPeoplesPetsStayBehind() {
        val staying = listOf(
            pet(tamed = false), pet(mine = false), pet(sitting = true), pet(mount = true), pet(busy = true)
        )
        assertTrue(PetSelection.select(staying, 8.0, 5).isEmpty())
    }

    @Test
    fun petsBeyondTheRadiusStayButOneOnTheEdgeComes() {
        val edge = pet(distance = 8.0)
        val far = pet(distance = 8.1)
        assertEquals(listOf(edge.id), PetSelection.select(listOf(far, edge), 8.0, 5))
    }

    @Test
    fun theNearestPetsAreTakenFirstUpToTheLimit() {
        val a = pet(distance = 5.0)
        val b = pet(distance = 1.0)
        val c = pet(distance = 3.0)
        assertEquals(listOf(b.id, c.id), PetSelection.select(listOf(a, b, c), 8.0, 2))
    }

    @Test
    fun aLimitOfZeroTakesNone() {
        assertTrue(PetSelection.select(listOf(pet()), 8.0, 0).isEmpty())
    }
}
