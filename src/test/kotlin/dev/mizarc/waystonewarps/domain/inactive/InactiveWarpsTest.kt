package dev.mizarc.waystonewarps.domain.inactive

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which waystones count as inactive: owner and every co-owner gone, and nobody near the waystone either. */
class InactiveWarpsTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val owner = UUID.randomUUID()
    private val helper = UUID.randomUUID()

    private fun daysAgo(days: Long): Instant = now.minus(Duration.ofDays(days))

    private fun warp(id: UUID = UUID.randomUUID(), by: UUID = owner) = Warp(
        id, by, daysAgo(400), "W", UUID.randomUUID(), Position3D(0, 64, 0), "LODESTONE", IconMeta(), "LODESTONE", WarpAccess.PUBLIC
    )

    private fun entry(people: Set<UUID> = setOf(owner), quietFor: Long = 200, warp: Warp = warp()) =
        InactiveWarps.Entry(warp, people, daysAgo(quietFor))

    private fun seen(vararg pairs: Pair<UUID, Instant?>): (UUID) -> Instant? = { id -> pairs.toMap()[id] }

    @Test
    fun aWaystoneWhoseOwnerAndCoOwnersAreGoneIsInactive() {
        val found = InactiveWarps.find(listOf(entry(setOf(owner, helper))), now, 30, seen(owner to daysAgo(90), helper to daysAgo(60)))
        assertEquals(1, found.size)
    }

    @Test
    fun oneCoOwnerWhoWasSeenRecentlyKeepsItActive() {
        val found = InactiveWarps.find(listOf(entry(setOf(owner, helper))), now, 30, seen(owner to daysAgo(90), helper to daysAgo(2)))
        assertTrue(found.isEmpty())
    }

    @Test
    fun anOwnerWhoWasSeenRecentlyKeepsItActive() {
        val found = InactiveWarps.find(listOf(entry()), now, 30, seen(owner to daysAgo(5)))
        assertTrue(found.isEmpty())
    }

    @Test
    fun anUnknownLastVisitIsNeverTakenAsGone() {
        assertTrue(InactiveWarps.find(listOf(entry()), now, 30, seen(owner to null)).isEmpty())
        // Also when only a co-owner is unknown
        assertTrue(InactiveWarps.find(listOf(entry(setOf(owner, helper))), now, 30, seen(owner to daysAgo(90))).isEmpty())
    }

    @Test
    fun aRecentVisitToTheWaystoneKeepsItActiveEvenIfEveryoneIsGone() {
        val found = InactiveWarps.find(listOf(entry(quietFor = 3)), now, 30, seen(owner to daysAgo(90)))
        assertTrue(found.isEmpty())
    }

    @Test
    fun exactlyTheLimitIsStillActiveAndOneSecondOverIsNot() {
        val onTheLine = InactiveWarps.Entry(warp(), setOf(owner), daysAgo(30))
        assertTrue(InactiveWarps.find(listOf(onTheLine), now, 30, seen(owner to daysAgo(30))).isEmpty())
        val over = InactiveWarps.Entry(warp(), setOf(owner), daysAgo(30).minusSeconds(1))
        assertEquals(1, InactiveWarps.find(listOf(over), now, 30, seen(owner to daysAgo(30).minusSeconds(1))).size)
    }

    @Test
    fun zeroOrNegativeDaysFindsNothing() {
        val gone = seen(owner to daysAgo(900))
        assertTrue(InactiveWarps.find(listOf(entry(quietFor = 800)), now, 0, gone).isEmpty())
        assertTrue(InactiveWarps.find(listOf(entry(quietFor = 800)), now, -5, gone).isEmpty())
    }

    @Test
    fun lastActivityIsTheLatestSignOfLife() {
        val found = InactiveWarps.find(listOf(entry(setOf(owner, helper), quietFor = 100)), now, 30,
            seen(owner to daysAgo(70), helper to daysAgo(45)))
        assertEquals(daysAgo(45), found.single().lastActivity)
    }

    @Test
    fun theQuietestComeFirstAndTheOrderIsStable() {
        val older = entry(quietFor = 300, warp = warp())
        val newer = entry(quietFor = 100, warp = warp())
        val lookup = seen(owner to daysAgo(500))
        val found = InactiveWarps.find(listOf(newer, older), now, 30, lookup)
        assertEquals(listOf(older.warp.id, newer.warp.id), found.map { it.warp.id })
        assertEquals(found.map { it.warp.id }, InactiveWarps.find(listOf(older, newer), now, 30, lookup).map { it.warp.id })
    }

    @Test
    fun onlyQuietWaystonesNeedTheirPeopleLookedUp() {
        val quiet = entry(quietFor = 100)
        val busy = entry(quietFor = 1)
        assertEquals(listOf(quiet), InactiveWarps.candidates(listOf(quiet, busy), now, 30))
        assertTrue(InactiveWarps.candidates(listOf(quiet, busy), now, 0).isEmpty())
    }

    @Test
    fun theActionIsReadAnyCaseAndFallsBackToFlag() {
        assertEquals(InactiveAction.REMOVE, InactiveAction.parse("remove"))
        assertEquals(InactiveAction.GLOBAL, InactiveAction.parse(" Global "))
        assertEquals(InactiveAction.FLAG, InactiveAction.parse("FLAG"))
        assertEquals(InactiveAction.FLAG, InactiveAction.parse("delete everything"))
        assertEquals(InactiveAction.FLAG, InactiveAction.parse(null))
    }

    @Test
    fun daysAgoCountsWholeDaysAndNeverGoesNegative() {
        assertEquals(45, InactiveWarps.daysAgo(daysAgo(45).minusSeconds(3600), now))
        assertEquals(0, InactiveWarps.daysAgo(now.plusSeconds(500), now))
    }
}
