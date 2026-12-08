package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.UsageStatsService
import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageRepository
import java.time.Instant
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UsageStatsServiceTest {
    /** The stored rows, plus a record of every save and hooks to make a save fail or to count during it. */
    private class FakeUsageRepository : UsageRepository {
        val warps = LinkedHashMap<UUID, UsageCount>()
        val players = LinkedHashMap<UUID, UsageCount>()
        val savedWarps = mutableListOf<Pair<UUID, UsageCount>>()
        val savedPlayers = mutableListOf<Pair<UUID, UsageCount>>()
        val pairs = LinkedHashMap<Pair<UUID, UUID>, Long>()
        val savedPairs = mutableListOf<Triple<UUID, UUID, Long>>()
        var loads = 0
        var failLoad = false
        var failNextWarpSave = false
        var duringNextWarpSave: (() -> Unit)? = null

        override fun loadWarpUsage(): Map<UUID, UsageCount> {
            loads++
            if (failLoad) throw IllegalStateException("unreadable row")
            return warps.toMap()
        }

        override fun loadPlayerUsage(): Map<UUID, UsageCount> {
            loads++
            if (failLoad) throw IllegalStateException("unreadable row")
            return players.toMap()
        }

        override fun saveWarpUsage(warpId: UUID, usage: UsageCount) {
            if (failNextWarpSave) {
                failNextWarpSave = false
                throw IllegalStateException("disk full")
            }
            savedWarps += warpId to usage
            warps[warpId] = usage
            duringNextWarpSave?.let { hook -> duringNextWarpSave = null; hook() }
        }

        override fun loadWarpPlayerUsage(): Map<Pair<UUID, UUID>, Long> {
            loads++
            if (failLoad) throw IllegalStateException("unreadable row")
            return pairs.toMap()
        }

        override fun saveWarpPlayerUsage(playerId: UUID, warpId: UUID, teleports: Long) {
            savedPairs += Triple(playerId, warpId, teleports)
            pairs[playerId to warpId] = teleports
        }

        override fun savePlayerUsage(playerId: UUID, usage: UsageCount) {
            savedPlayers += playerId to usage
            players[playerId] = usage
        }
    }

    private val quiet: Logger = Logger.getLogger("UsageStatsServiceTest").also { it.useParentHandlers = false; it.level = Level.OFF }
    private val repo = FakeUsageRepository()
    private var millis = 1_000_000L
    private val warp = UUID.randomUUID()
    private val player = UUID.randomUUID()

    // Passes the clock by name: a trailing lambda would bind to the last parameter
    private fun service(enabled: Boolean = true, piggybackMillis: Long = 10_000L) =
        UsageStatsService(repo, enabled, quiet, piggybackMillis, clock = { millis })

    private fun at(ms: Long): Instant = Instant.ofEpochMilli(ms)

    @Test
    fun recordingBumpsTheWaystoneAndThePlayerAndTheirLastUsedTimes() {
        val stats = service()
        stats.record(warp, player, at(5_000))
        stats.record(warp, player, at(9_000))
        val otherWarp = UUID.randomUUID()
        stats.record(otherWarp, player, at(7_000))

        assertEquals(2, stats.teleportsOf(warp))
        assertEquals(1, stats.teleportsOf(otherWarp))
        assertEquals(3, stats.playerTeleports(player))
        assertEquals(3, stats.totalTeleports())
        assertEquals(at(9_000), stats.lastUsedOf(warp))
        assertEquals(at(9_000), stats.playerLastUsed(player))
        assertNull(stats.lastUsedOf(UUID.randomUUID()))
        assertEquals(0, stats.teleportsOf(UUID.randomUUID()))
    }

    @Test
    fun lastUsedNeverMovesBackward() {
        val stats = service()
        stats.record(warp, player, at(9_000))
        stats.record(warp, player, at(2_000))
        assertEquals(at(9_000), stats.lastUsedOf(warp))
        assertEquals(2, stats.teleportsOf(warp))
    }

    @Test
    fun savedTotalsAreAbsoluteAndIncludeWhatWasStored() {
        repo.warps[warp] = UsageCount(5, 100)
        repo.players[player] = UsageCount(40, 100)
        val stats = service()
        stats.record(warp, player, at(5_000))
        stats.record(warp, player, at(6_000))

        assertEquals(3, stats.flush())
        assertEquals(listOf(warp to UsageCount(7, 6_000)), repo.savedWarps)
        assertEquals(listOf(player to UsageCount(42, 6_000)), repo.savedPlayers)
    }

    @Test
    fun savingTwiceInARowSavesNothingTheSecondTime() {
        val stats = service()
        stats.record(warp, player, at(5_000))
        assertEquals(3, stats.dirtyCount())
        assertEquals(3, stats.flush())
        assertEquals(0, stats.dirtyCount())
        assertEquals(0, stats.flush())
        assertEquals(1, repo.savedWarps.size)
    }

    @Test
    fun aTeleportCountedDuringASaveIsSavedNextTime() {
        val stats = service()
        stats.record(warp, player, at(5_000))
        repo.duringNextWarpSave = { stats.record(warp, player, at(6_000)) }

        stats.flush()
        assertEquals(1, repo.savedWarps.single().second.teleports, "the first save held the total as it was taken")
        assertEquals(3, stats.dirtyCount(), "the new teleport marks all three counters changed again")

        stats.flush()
        assertEquals(2, repo.savedWarps.last().second.teleports)
        assertEquals(2, repo.warps.getValue(warp).teleports, "nothing was lost")
    }

    @Test
    fun aFailedSaveIsRetriedWithTheTotalNotAnIncrement() {
        val stats = service()
        stats.record(warp, player, at(5_000))
        repo.failNextWarpSave = true

        assertEquals(2, stats.flush(), "only the waystone counter failed")
        assertTrue(repo.savedWarps.isEmpty())
        assertEquals(1, stats.dirtyCount())

        stats.flush()
        assertEquals(UsageCount(1, 5_000), repo.savedWarps.single().second, "retrying must not count the teleport twice")
    }

    @Test
    fun theWriterOnlyGetsCountersWhenSomethingChangedAndEnoughTimePassed() {
        val stats = service()
        assertNull(stats.takeChangesIfDue(), "nothing changed")

        stats.record(warp, player, at(5_000))
        millis += 9_999
        assertNull(stats.takeChangesIfDue(), "saved too recently")
        assertEquals(3, stats.dirtyCount())

        millis += 1
        val snapshot = assertNotNull(stats.takeChangesIfDue())
        assertEquals(UsageCount(1, 5_000), snapshot.warps.getValue(warp))
        assertEquals(UsageCount(1, 5_000), snapshot.players.getValue(player))
        assertEquals(0, stats.dirtyCount())

        stats.record(warp, player, at(6_000))
        assertNull(stats.takeChangesIfDue(), "the wait starts again after each save")
    }

    @Test
    fun theFinalSaveWritesEveryCounterTouchedThisRunEvenIfAlreadySaved() {
        val stats = service()
        stats.record(warp, player, at(5_000))
        stats.flush()
        repo.savedWarps.clear(); repo.savedPlayers.clear()
        // A stale value in the database, as an out-of-order save could leave
        repo.warps[warp] = UsageCount(0, 0)

        assertEquals(3, stats.flushAll())
        assertEquals(listOf(warp to UsageCount(1, 5_000)), repo.savedWarps)
        assertEquals(0, stats.dirtyCount())
    }

    @Test
    fun theTopListsAreOrderedByTeleportsThenByMostRecentUse() {
        repo.warps[UUID(0, 1)] = UsageCount(3, 100)
        repo.warps[UUID(0, 2)] = UsageCount(9, 50)
        repo.warps[UUID(0, 3)] = UsageCount(3, 200)
        repo.warps[UUID(0, 4)] = UsageCount(0, 0)
        val stats = service()

        assertEquals(listOf(UUID(0, 2), UUID(0, 3), UUID(0, 1)), stats.topWarps(10).map { it.id })
        assertEquals(listOf(UUID(0, 2), UUID(0, 3)), stats.topWarps(2).map { it.id })
        assertEquals(9, stats.topWarps(1).single().teleports)
        assertEquals(at(50), stats.topWarps(1).single().lastUsed)
        assertTrue(stats.topWarps(0).isEmpty())
        assertTrue(stats.topWarps(-3).isEmpty())
    }

    @Test
    fun theTopPlayersAreRanked() {
        val busy = UUID.randomUUID(); val quietOne = UUID.randomUUID()
        val stats = service()
        stats.record(warp, quietOne, at(1_000))
        repeat(3) { stats.record(warp, busy, at(2_000)) }
        assertEquals(listOf(busy, quietOne), stats.topPlayers(5).map { it.id })
        assertEquals(3, stats.topPlayers(1).single().teleports)
    }

    @Test
    fun withTheOptionOffNothingIsLoadedCountedOrSaved() {
        repo.warps[warp] = UsageCount(5, 5)
        val stats = service(enabled = false)

        stats.record(warp, player, at(1_000))
        assertFalse(stats.enabled)
        assertEquals(0, repo.loads)
        assertEquals(0, stats.teleportsOf(warp))
        assertEquals(0, stats.totalTeleports())
        assertTrue(stats.topWarps(5).isEmpty())
        assertEquals(0, stats.flush())
        assertEquals(0, stats.flushAll())
        assertNull(stats.takeChangesIfDue())
        assertTrue(repo.savedWarps.isEmpty() && repo.savedPlayers.isEmpty())
    }

    @Test
    fun storedCountersThatCannotBeReadKeepTheServiceOffAndTouchNothing() {
        repo.failLoad = true
        val stats = service()

        stats.record(warp, player, at(1_000))
        assertFalse(stats.enabled)
        assertEquals(0, stats.flush())
        assertEquals(0, stats.flushAll())
        assertTrue(repo.savedWarps.isEmpty(), "a smaller total must never be saved over the stored one")
    }

    @Test
    fun eachPlayerAndWaystonePairIsCountedSeparately() {
        val other = UUID.randomUUID(); val warp2 = UUID.randomUUID()
        val stats = service()
        stats.record(warp, player, at(1_000)); stats.record(warp, player, at(2_000))
        stats.record(warp, other, at(3_000)); stats.record(warp2, player, at(4_000))

        assertEquals(2, stats.playerWarpTeleports(player, warp))
        assertEquals(1, stats.playerWarpTeleports(other, warp))
        assertEquals(1, stats.playerWarpTeleports(player, warp2))
        assertEquals(0, stats.playerWarpTeleports(other, warp2))
    }

    @Test
    fun pairTotalsAreSavedAbsoluteOnceAndContinueAfterAReload() {
        repo.pairs[player to warp] = 5_000_000_000L
        val stats = service()
        stats.record(warp, player, at(1_000))
        assertEquals(5_000_000_001L, stats.playerWarpTeleports(player, warp))

        stats.flush()
        assertEquals(listOf(Triple(player, warp, 5_000_000_001L)), repo.savedPairs)
        assertEquals(0, stats.flush(), "a second save with no change saves nothing")
        assertEquals(1, repo.savedPairs.size)

        val reloaded = service()
        reloaded.record(warp, player, at(2_000))
        assertEquals(5_000_000_002L, reloaded.playerWarpTeleports(player, warp))
    }

    @Test
    fun withTheOptionOffPairsAreZeroAndNeverSaved() {
        repo.pairs[player to warp] = 9
        val stats = service(enabled = false)
        stats.record(warp, player, at(1_000))
        assertEquals(0, stats.playerWarpTeleports(player, warp))
        assertEquals(0, stats.flushAll())
        assertTrue(repo.savedPairs.isEmpty())
    }

    @Test
    fun manyThreadsCountingAtOnceLoseNothing() {
        val stats = service()
        val warps = List(4) { UUID.randomUUID() }
        val threads = List(8) { n ->
            Thread { repeat(1_000) { i -> stats.record(warps[(n + i) % 4], player, at(1_000L + i)) } }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }

        assertEquals(8_000, stats.playerTeleports(player))
        assertEquals(8_000, warps.sumOf { stats.teleportsOf(it) })
        assertEquals(8_000, stats.totalTeleports())
        stats.flush()
        assertEquals(8_000, repo.players.getValue(player).teleports)
        assertEquals(8_000, repo.warps.values.sumOf { it.teleports })
    }

    @Test
    fun theRowCountsFollowTheCountersAndAreZeroWhenOff() {
        repo.warps[warp] = UsageCount(5, 100)
        repo.players[player] = UsageCount(40, 100)
        val stats = service()
        assertEquals(1, stats.warpRows())
        assertEquals(1, stats.playerRows())

        stats.record(UUID.randomUUID(), player, at(5_000))
        assertEquals(2, stats.warpRows(), "a waystone counted for the first time gets a row")
        assertEquals(1, stats.playerRows())

        val off = service(enabled = false)
        assertEquals(0, off.warpRows())
        assertEquals(0, off.playerRows())
    }
}
