package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.positioning.distanceInBlocks
import dev.mizarc.waystonewarps.domain.warps.Warp
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The extra ways to order the waystone list: recently used and nearest first. */
class WarpSortModesTest {
    private val owner = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val here = WorldPoint(world, 0.5, 64.5, 0.5)

    private fun at(name: String, x: Int, inWorld: UUID = world) = testWarpAt(owner, Position3D(x, 64, 0), inWorld, name)
    private fun names(list: List<Warp>) = list.map { it.name }

    @Test
    fun nearestPutsTheClosestFirstAndOtherWorldsLastAlphabetically() {
        val far = at("Far", 100)
        val near = at("Near", 3)
        val middle = at("Middle", 20)
        val otherB = at("B other", 1, UUID.randomUUID())
        val otherA = at("A other", 500, UUID.randomUUID())
        val sorted = sortWarps(listOf(far, otherB, near, otherA, middle), emptySet(), WarpSortMode.NEAREST, emptyMap(), here)
        assertEquals(listOf("Near", "Middle", "Far", "A other", "B other"), names(sorted))
    }

    @Test
    fun nearestWithoutAPlaceFallsBackToTheDefaultOrder() {
        val b = at("B", 1)
        val a = at("A", 50)
        val fav = at("Z", 5)
        val sorted = sortWarps(listOf(b, a, fav), setOf(fav.id), WarpSortMode.NEAREST, emptyMap(), null)
        assertEquals(listOf("Z", "A", "B"), names(sorted))
    }

    @Test
    fun recentPutsTheLastUsedFirstAndNeverUsedLastAlphabetically() {
        val old = at("Old", 1)
        val newest = at("Newest", 2)
        val neverB = at("Never B", 3)
        val neverA = at("Never A", 4)
        val visits = mapOf(old.id to Instant.parse("2026-01-01T00:00:00Z"), newest.id to Instant.parse("2026-06-01T00:00:00Z"))
        val sorted = sortWarps(listOf(neverB, old, neverA, newest), emptySet(), WarpSortMode.RECENT, visits, here)
        assertEquals(listOf("Newest", "Old", "Never A", "Never B"), names(sorted))
    }

    @Test
    fun favouritesFirstModeIsTheOriginalOrder() {
        val a = at("A", 1)
        val b = at("B", 2)
        val c = at("C", 3)
        val sorted = sortWarps(listOf(c, b, a), setOf(c.id), WarpSortMode.FAVOURITES_FIRST, emptyMap(), here)
        assertEquals(listOf("C", "A", "B"), names(sorted))
        assertEquals(names(sortFavouritesFirst(listOf(c, b, a), setOf(c.id))), names(sorted))
    }

    @Test
    fun aWarpListedTwiceAppearsOnceInEveryMode() {
        val warp = at("Home", 1)
        for (mode in WarpSortMode.entries) {
            assertEquals(1, sortWarps(listOf(warp, warp), emptySet(), mode, emptyMap(), here).size, mode.name)
        }
    }

    @Test
    fun aDiscoveryThatWasNeverUsedDoesNotCountAsRecent() {
        val discoveredAt = Instant.parse("2026-03-01T00:00:00Z")
        val unused = Discovery(UUID.randomUUID(), owner, discoveredAt)
        val used = Discovery(UUID.randomUUID(), owner, discoveredAt, discoveredAt.plusSeconds(60), false)
        val visits = recentVisits(listOf(unused, used))
        assertEquals(setOf(used.warpId), visits.keys)
        assertEquals(discoveredAt.plusSeconds(60), visits[used.warpId])
    }

    @Test
    fun distanceIsMeasuredToTheMiddleOfTheBlockAndIsNullInAnotherWorld() {
        assertEquals(3.0, distanceInBlocks(at("A", 3), here))
        assertNull(distanceInBlocks(at("B", 3, UUID.randomUUID()), here))
    }

    @Test
    fun theModesCycleInBothDirections() {
        assertEquals(WarpSortMode.RECENT, WarpSortMode.FAVOURITES_FIRST.next())
        assertEquals(WarpSortMode.FAVOURITES_FIRST, WarpSortMode.NEAREST.next())
        assertEquals(WarpSortMode.NEAREST, WarpSortMode.FAVOURITES_FIRST.previous())
        assertTrue(WarpSortMode.entries.all { it.next().previous() == it })
    }
}
