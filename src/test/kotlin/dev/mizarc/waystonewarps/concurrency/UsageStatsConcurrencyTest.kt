package dev.mizarc.waystonewarps.concurrency

import dev.mizarc.waystonewarps.application.services.UsageStatsService
import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageRepository
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Many threads counting teleports on UsageStatsService: exact totals, consistent dirty count, nothing lost by a flush. */
class UsageStatsConcurrencyTest {
    private class Repo : UsageRepository {
        val warps = ConcurrentHashMap<UUID, UsageCount>()
        val players = ConcurrentHashMap<UUID, UsageCount>()
        val pairs = ConcurrentHashMap<Pair<UUID, UUID>, Long>()
        override fun loadWarpUsage(): Map<UUID, UsageCount> = emptyMap()
        override fun loadPlayerUsage(): Map<UUID, UsageCount> = emptyMap()
        override fun saveWarpUsage(warpId: UUID, usage: UsageCount) { warps[warpId] = usage }
        override fun savePlayerUsage(playerId: UUID, usage: UsageCount) { players[playerId] = usage }
        override fun saveWarpPlayerUsage(playerId: UUID, warpId: UUID, teleports: Long) { pairs[playerId to warpId] = teleports }
    }

    private val quiet = Logger.getLogger("usage-concurrency-test").apply { level = Level.OFF; useParentHandlers = false }
    private fun service(repo: UsageRepository = Repo(), clock: FakeClock = FakeClock()) =
        UsageStatsService(repo, true, quiet, clock = { clock.read() })

    @Test fun concurrentRecordsGiveExactTotals() {
        val threads = 8
        val each = 500 * repeatFactor
        val stats = service()
        val warp = UUID.randomUUID()
        val players = List(threads) { UUID.randomUUID() }
        runConcurrently(threads) { i -> repeat(each) { stats.record(warp, players[i], Instant.ofEpochMilli(1_000L + it)) } }
        assertEquals((threads * each).toLong(), stats.teleportsOf(warp))
        assertEquals((threads * each).toLong(), stats.totalTeleports())
        for (p in players) {
            assertEquals(each.toLong(), stats.playerTeleports(p))
            assertEquals(each.toLong(), stats.playerWarpTeleports(p, warp))
        }
    }

    @Test fun oneTeleportMakesThreeDirtyCounters() {
        val stats = service()
        stats.record(UUID.randomUUID(), UUID.randomUUID(), Instant.ofEpochMilli(5))
        assertEquals(3, stats.dirtyCount())
    }

    @Test fun dirtyCountEqualsTheDistinctCountersTouched() {
        val seed = 20261209L
        val stats = service()
        val warps = List(5) { UUID.randomUUID() }
        val players = List(8) { UUID.randomUUID() }
        val seenWarps = ConcurrentHashMap.newKeySet<UUID>()
        val seenPlayers = ConcurrentHashMap.newKeySet<UUID>()
        val seenPairs = ConcurrentHashMap.newKeySet<Pair<UUID, UUID>>()
        runConcurrently(6) { i ->
            val random = java.util.Random(seed + i)
            repeat(300 * repeatFactor) {
                val w = warps[random.nextInt(warps.size)]
                val p = players[random.nextInt(players.size)]
                stats.record(w, p, Instant.ofEpochMilli(10L + it))
                seenWarps += w; seenPlayers += p; seenPairs += (p to w)
            }
        }
        assertEquals(seenWarps.size + seenPlayers.size + seenPairs.size, stats.dirtyCount(), "seed $seed")
    }

    @Test fun lastUsedIsTheLargestTimeRecorded() {
        val stats = service()
        val warp = UUID.randomUUID()
        val player = UUID.randomUUID()
        runConcurrently(8) { i -> repeat(200) { stats.record(warp, player, Instant.ofEpochMilli(1_000L + i * 1_000L + it)) } }
        assertEquals(Instant.ofEpochMilli(1_000L + 7 * 1_000L + 199), stats.lastUsedOf(warp))
        assertEquals(Instant.ofEpochMilli(1_000L + 7 * 1_000L + 199), stats.playerLastUsed(player))
    }

    @Test fun twoSaversNeverTakeTheSameCounter() {
        repeat(100 * repeatFactor) {
            val stats = service()
            stats.record(UUID.randomUUID(), UUID.randomUUID(), Instant.ofEpochMilli(7))
            val taken = AtomicInteger()
            runConcurrently(2) { taken.addAndGet(stats.takeChanges().size) }
            assertEquals(3, taken.get(), "one teleport has 3 counters, each taken exactly once")
        }
    }

    @Test fun flushingWhileRecordingLosesNothing() {
        val repo = Repo()
        val stats = service(repo)
        val warp = UUID.randomUUID()
        val players = List(4) { UUID.randomUUID() }
        val each = 1_000 * repeatFactor
        val writersLeft = AtomicInteger(players.size)
        val stop = AtomicBoolean(false)
        runConcurrently(players.size + 2) { i ->
            if (i < players.size) {
                repeat(each) { stats.record(warp, players[i], Instant.ofEpochMilli(100L + it)) }
                if (writersLeft.decrementAndGet() == 0) stop.set(true)
            } else {
                while (!stop.get()) stats.flush()
            }
        }
        stats.flushAll()
        assertEquals((players.size * each).toLong(), repo.warps[warp]?.teleports, "stored warp total")
        for (p in players) {
            assertEquals(each.toLong(), repo.players[p]?.teleports, "stored player total")
            assertEquals(each.toLong(), repo.pairs[p to warp], "stored pair total")
        }
        assertEquals(0, stats.dirtyCount())
    }

    @Test fun savedTotalsNeverExceedWhatWasCounted() {
        val repo = Repo()
        val stats = service(repo)
        val warp = UUID.randomUUID()
        val player = UUID.randomUUID()
        val stop = AtomicBoolean(false)
        runConcurrently(3) { i ->
            if (i == 0) {
                repeat(2_000 * repeatFactor) { stats.record(warp, player, Instant.ofEpochMilli(1L + it)) }
                stop.set(true)
            } else {
                while (!stop.get()) {
                    stats.flush()
                    assertTrue((repo.warps[warp]?.teleports ?: 0L) <= stats.teleportsOf(warp), "a saved total is ahead of the memory total")
                }
            }
        }
    }
}
