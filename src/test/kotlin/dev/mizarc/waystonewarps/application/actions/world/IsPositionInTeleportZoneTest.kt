package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The zone around a waystone: 3x3 wide, from one block below to the waystone's own height. */
class IsPositionInTeleportZoneTest {
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val action = IsPositionInTeleportZone(repo)

    init { repo.add(testWarpAt(UUID.randomUUID(), Position3D(10, 64, 10), world)) }

    private fun inZone(x: Int, y: Int, z: Int, w: UUID = world) = action.execute(Position3D(x, y, z), w)

    @Test
    fun everyBlockOfTheZoneCounts() {
        for (x in 9..11) for (y in 63..64) for (z in 9..11) assertTrue(inZone(x, y, z), "$x,$y,$z")
    }

    @Test
    fun theBlocksJustOutsideDoNot() {
        assertFalse(inZone(12, 64, 10)); assertFalse(inZone(8, 64, 10))
        assertFalse(inZone(10, 64, 12)); assertFalse(inZone(10, 64, 8))
        assertFalse(inZone(10, 65, 10), "the zone does not extend above the waystone")
        assertFalse(inZone(10, 62, 10))
    }

    @Test
    fun otherWorldsAreIgnored() {
        assertFalse(inZone(10, 64, 10, UUID.randomUUID()))
    }

    @Test
    fun anyWaystoneInTheWorldCanOwnTheZone() {
        repo.add(testWarpAt(UUID.randomUUID(), Position3D(100, 70, 100), world))
        assertTrue(inZone(101, 69, 99))
    }
}
