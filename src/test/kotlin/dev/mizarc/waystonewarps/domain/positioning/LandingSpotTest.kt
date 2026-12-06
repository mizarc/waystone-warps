package dev.mizarc.waystonewarps.domain.positioning

import dev.mizarc.waystonewarps.domain.positioning.LandingSpot.Candidate
import dev.mizarc.waystonewarps.domain.positioning.LandingSpot.Cell
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a player lands beside a waystone: the facing side if it is clear, else the best other side, never a chest. */
class LandingSpotTest {
    private val clear = Candidate(Cell.FREE, Cell.FREE, true)

    @Test
    fun theColumnTheyFaceIsUsedWhenNothingIsInTheWay() {
        assertEquals(Pair(0, 1), LandingSpot.choose(0f) { _, _ -> clear })       // south
        assertEquals(Pair(-1, 0), LandingSpot.choose(90f) { _, _ -> clear })     // east
        assertEquals(Pair(0, -1), LandingSpot.choose(180f) { _, _ -> clear })    // north
        assertEquals(Pair(0, -1), LandingSpot.choose(-170f) { _, _ -> clear })   // north from the other side
        assertEquals(Pair(1, 0), LandingSpot.choose(-90f) { _, _ -> clear })     // west
    }

    @Test
    fun preferredMatchesTheOldEightWayMapping() {
        assertEquals(Pair(-1, 1), LandingSpot.preferred(45f))
        assertEquals(Pair(-1, -1), LandingSpot.preferred(135f))
        assertEquals(Pair(1, -1), LandingSpot.preferred(-135f))
        assertEquals(Pair(1, 1), LandingSpot.preferred(-45f))
    }

    @Test
    fun orderListsEveryColumnOnceStartingWithTheFacingOne() {
        val order = LandingSpot.order(0f)
        assertEquals(8, order.toSet().size)
        assertEquals(Pair(0, 1), order.first())
        assertEquals(Pair(0, -1), order.last(), "the opposite side comes last")
        assertTrue(order.indexOf(Pair(-1, 1)) < 3 && order.indexOf(Pair(1, 1)) < 3, "the two neighbours of the facing side come next")
    }

    @Test
    fun aColumnNeedingNothingBrokenBeatsTheFacingOneThatNeedsClearing() {
        val facing = Pair(0, 1)
        val spot = LandingSpot.choose(0f) { dx, dz ->
            if (Pair(dx, dz) == facing) Candidate(Cell.CLEARABLE, Cell.CLEARABLE, true) else clear
        }
        assertEquals(Pair(-1, 1), spot, "the next column round is clear, so nothing gets broken")
    }

    @Test
    fun aContainerColumnIsNeverChosen() {
        val spot = LandingSpot.choose(0f) { dx, dz ->
            if (Pair(dx, dz) == Pair(0, 1)) Candidate(Cell.BLOCKED, Cell.FREE, true) else clear
        }
        assertTrue(spot != Pair(0, 1))
        // A blocked head block counts the same
        val other = LandingSpot.choose(0f) { dx, dz ->
            if (Pair(dx, dz) == Pair(0, 1)) Candidate(Cell.FREE, Cell.BLOCKED, true) else clear
        }
        assertTrue(other != Pair(0, 1))
    }

    @Test
    fun clearingIsStillBetterThanLandingWithNoFloor() {
        val spot = LandingSpot.choose(0f) { dx, dz ->
            if (Pair(dx, dz) == Pair(0, -1)) Candidate(Cell.CLEARABLE, Cell.CLEARABLE, true)
            else Candidate(Cell.FREE, Cell.FREE, false)
        }
        assertEquals(Pair(0, -1), spot)
    }

    @Test
    fun aTieGoesToTheColumnNearestTheFacingDirection() {
        val spot = LandingSpot.choose(90f) { _, _ -> Candidate(Cell.CLEARABLE, Cell.FREE, true) }
        assertEquals(Pair(-1, 0), spot)
    }

    @Test
    fun nothingIsChosenWhenEveryColumnIsBlocked() {
        assertNull(LandingSpot.choose(0f) { _, _ -> Candidate(Cell.BLOCKED, Cell.BLOCKED, true) })
    }

    @Test
    fun aTallColumnIsAsBadAsItsWorstBlock() {
        assertEquals(Cell.FREE, LandingSpot.worst(listOf(Cell.FREE, Cell.FREE)))
        assertEquals(Cell.CLEARABLE, LandingSpot.worst(listOf(Cell.FREE, Cell.CLEARABLE, Cell.FREE)))
        assertEquals(Cell.BLOCKED, LandingSpot.worst(listOf(Cell.CLEARABLE, Cell.FREE, Cell.BLOCKED)))
        assertEquals(Cell.FREE, LandingSpot.worst(emptyList()))
    }
}
