package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IsPositionInTeleportZoneTest {
    private val world = UUID.randomUUID()
    private val otherWorld = UUID.randomUUID()

    private fun repoWith(vararg spots: Pair<UUID, Position3D>): TestWarpRepository {
        val repo = TestWarpRepository()
        for ((worldId, position) in spots) {
            val warp = testWarp(UUID.randomUUID())
            warp.worldId = worldId
            warp.position = position
            repo.add(warp)
        }
        return repo
    }

    @Test
    fun `agrees with the zone shape on every block around a waystone`() {
        val center = Position3D(100, 64, -40)
        val action = IsPositionInTeleportZone(repoWith(world to center))
        for (x in 95..105) for (y in 59..69) for (z in -45..-35) {
            val target = Position3D(x, y, z)
            assertEquals(
                action.isInTeleportZone(center, target),
                action.execute(target, world),
                "block $x,$y,$z"
            )
        }
    }

    @Test
    fun `zone is 3 wide and 2 tall with the waystone on the top layer`() {
        val action = IsPositionInTeleportZone(repoWith(world to Position3D(0, 10, 0)))
        assertTrue(action.execute(Position3D(0, 10, 0), world))
        assertTrue(action.execute(Position3D(0, 9, 0), world))
        assertTrue(action.execute(Position3D(1, 9, -1), world))
        assertFalse(action.execute(Position3D(0, 11, 0), world))
        assertFalse(action.execute(Position3D(0, 8, 0), world))
        assertFalse(action.execute(Position3D(2, 10, 0), world))
        assertFalse(action.execute(Position3D(0, 10, -2), world))
    }

    @Test
    fun `only the waystones of that world count`() {
        val action = IsPositionInTeleportZone(repoWith(otherWorld to Position3D(0, 10, 0)))
        assertFalse(action.execute(Position3D(0, 10, 0), world))
        assertTrue(action.execute(Position3D(0, 10, 0), otherWorld))
    }

    @Test
    fun `finds the right waystone among many and none when there are none`() {
        val action = IsPositionInTeleportZone(repoWith(*Array(50) { world to Position3D(it * 10, 64, 0) }))
        assertTrue(action.execute(Position3D(231, 63, 1), world))
        assertFalse(action.execute(Position3D(235, 64, 0), world))
        assertFalse(IsPositionInTeleportZone(TestWarpRepository()).execute(Position3D(0, 0, 0), world))
    }
}
