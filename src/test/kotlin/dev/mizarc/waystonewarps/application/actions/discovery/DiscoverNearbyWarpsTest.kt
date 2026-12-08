package dev.mizarc.waystonewarps.application.actions.discovery

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Discovering a waystone by walking up to it. */
class DiscoverNearbyWarpsTest {
    private val owner = UUID.randomUUID()
    private val player = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val warps = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val effects = TestWorldEffects()
    private var regionAllows = true
    private val action = DiscoverNearbyWarps(
        warps, discoveries, whitelists, coOwners, DiscoverWarp(discoveries, effects),
        canDiscover = { _, _ -> regionAllows }
    )

    private fun waystone(x: Int, access: WarpAccess = WarpAccess.PUBLIC, inWorld: UUID = world, by: UUID = owner) =
        testWarpAt(by, Position3D(x, 64, 0), inWorld).also { it.accessLevel = access; warps.add(it) }

    private fun walk(radius: Int = 10, bypass: Boolean = false, at: WorldPoint = WorldPoint(world, 0.5, 64.5, 0.5)) =
        action.execute(player, at, radius, bypass)

    @Test
    fun aWaystoneInsideTheRadiusIsDiscoveredOnceAndAnnounced() {
        val near = waystone(5)
        assertEquals(listOf(near), walk())
        assertEquals(listOf("warpDiscovered"), effects.calls)
        assertTrue(walk().isEmpty(), "already discovered, so nothing new")
    }

    @Test
    fun aWaystoneOutsideTheRadiusOrInAnotherWorldIsLeftAlone() {
        waystone(11)
        waystone(2, inWorld = UUID.randomUUID())
        assertTrue(walk().isEmpty())
        assertTrue(discoveries.discoveries.isEmpty())
    }

    @Test
    fun aRegionThatForbidsDiscoveryKeepsTheWaystoneUndiscoveredUntilItAllowsIt() {
        val near = waystone(5)
        regionAllows = false
        assertTrue(walk().isEmpty())
        assertTrue(discoveries.discoveries.isEmpty())
        regionAllows = true
        assertEquals(listOf(near), walk())
    }

    @Test
    fun aRadiusOfZeroIsOff() {
        waystone(1)
        assertTrue(walk(radius = 0).isEmpty())
    }

    @Test
    fun ownWaystonesCoOwnedOnesAndGlobalOnesNeedNoDiscovery() {
        waystone(1, by = player)
        waystone(2).also { coOwners.grant(it.id, player) }
        waystone(3, WarpAccess.GLOBAL)
        assertTrue(walk().isEmpty())
    }

    @Test
    fun aPrivateWaystoneIsOnlyFoundByTheWhitelistedOrWhoBypass() {
        val hidden = waystone(4, WarpAccess.PRIVATE)
        assertTrue(walk().isEmpty())
        assertEquals(listOf(hidden), walk(bypass = true))
    }

    @Test
    fun aWhitelistedPlayerFindsAPrivateWaystone() {
        val hidden = waystone(4, WarpAccess.PRIVATE)
        whitelists.add(Whitelist(hidden.id, player))
        assertEquals(listOf(hidden), walk())
    }

    @Test
    fun heightCountsTowardsTheDistance() {
        val tower = waystone(0)
        assertTrue(walk(radius = 10, at = WorldPoint(world, 0.5, 80.5, 0.5)).isEmpty(), "16 blocks up is out of range")
        assertEquals(listOf(tower), walk(radius = 10, at = WorldPoint(world, 0.5, 70.5, 0.5)))
    }

    @Test
    fun aWaystoneInTheNeighbouringChunkWithinTheRadiusIsFound() {
        // The player stands at x=15.5 (chunk 0); the waystone at x=17 is in chunk 1, 1.5 blocks away
        val next = waystone(17)
        assertEquals(listOf(next), walk(radius = 4, at = WorldPoint(world, 15.5, 64.5, 0.5)))
    }

    @Test
    fun aWaystoneJustOutsideTheRadiusIsNotFoundAcrossAChunkBorder() {
        waystone(21)
        assertTrue(walk(radius = 4, at = WorldPoint(world, 15.5, 64.5, 0.5)).isEmpty())
    }

    @Test
    fun negativeCoordinatesUseTheRightChunks() {
        // x=-1 is in chunk -1, the player at x=0.5 is in chunk 0
        val behind = waystone(-1)
        assertEquals(listOf(behind), walk(radius = 4))
        val far = waystone(-20)
        assertTrue(walk(radius = 4, at = WorldPoint(world, -9.5, 64.5, 0.5)).isEmpty(), "11 blocks from -20 is out")
        assertEquals(listOf(far), walk(radius = 4, at = WorldPoint(world, -17.5, 64.5, 0.5)))
    }
}
