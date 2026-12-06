package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.BreakWarpResult
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Breaking takes three hits, and the last one must leave nothing behind that could dangle in the database. */
class BreakWarpBlockTest {
    private val owner = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val spot = Position3D(10, 64, 10)
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()
    private val action = BreakWarpBlock(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications)
    private val warp = testWarpAt(owner, spot, world).also { repo.add(it) }

    @Test
    fun nothingThereIsNotFound() {
        assertEquals(BreakWarpResult.WarpNotFound, action.execute(Position3D(0, 0, 0), world))
        assertEquals(BreakWarpResult.WarpNotFound, action.execute(spot, UUID.randomUUID()), "same spot, other world")
    }

    @Test
    fun theFirstTwoHitsOnlyCountDown() {
        assertEquals(BreakWarpResult.Breaking(2), action.execute(spot, world))
        assertEquals(BreakWarpResult.Breaking(1), action.execute(spot, world))
        assertEquals(warp, repo.getById(warp.id))
        assertTrue(effects.calls.isEmpty())
    }

    @Test
    fun theThirdHitDestroysItAndCleansEverything() {
        val friend = UUID.randomUUID()
        val otherWarp = testWarpAt(owner, Position3D(50, 64, 50), world).also { repo.add(it) }
        discoveries.add(Discovery(warp.id, owner, Instant.now()))
        discoveries.add(Discovery(warp.id, friend, Instant.now()))
        discoveries.add(Discovery(otherWarp.id, friend, Instant.now()))
        whitelists.add(Whitelist(warp.id, friend))
        whitelists.add(Whitelist(otherWarp.id, friend))
        coOwners.grant(warp.id, friend)
        coOwners.grant(otherWarp.id, friend)
        notifications.setEnabled(warp.id, friend, true)

        action.execute(spot, world); action.execute(spot, world)
        val result = action.execute(spot, world)

        assertEquals(BreakWarpResult.Success(warp), result)
        assertNull(repo.getById(warp.id))
        assertTrue(discoveries.getByWarp(warp.id).isEmpty())
        assertTrue(whitelists.getByWarp(warp.id).isEmpty())
        assertTrue(coOwners.coOwnersOf(warp.id).isEmpty())
        assertTrue(warp.id in notifications.clearedWarps)
        assertEquals(listOf("revertStructure", "removeParticles", "removeHologram", "warpDeleted"), effects.calls)
        // ...and nothing belonging to a different waystone was touched
        assertEquals(otherWarp, repo.getById(otherWarp.id))
        assertEquals(1, discoveries.getByWarp(otherWarp.id).size)
        assertEquals(listOf(friend), whitelists.getByWarp(otherWarp.id))
        assertEquals(listOf(friend), coOwners.coOwnersOf(otherWarp.id))
    }

    @Test
    fun hitsMoreThanTenSecondsApartDoNotAddUp() {
        var now = 1_000L
        val timed = BreakWarpBlock(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, clock = { now })
        assertEquals(BreakWarpResult.Breaking(2), timed.execute(spot, world))
        now += 11_000
        assertEquals(BreakWarpResult.Breaking(2), timed.execute(spot, world), "the earlier hit has expired")
        now += 1_000
        assertEquals(BreakWarpResult.Breaking(1), timed.execute(spot, world))
        assertEquals(warp, repo.getById(warp.id))
    }
}
