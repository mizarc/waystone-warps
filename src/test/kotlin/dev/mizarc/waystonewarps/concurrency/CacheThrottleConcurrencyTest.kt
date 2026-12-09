package dev.mizarc.waystonewarps.concurrency

import dev.mizarc.waystonewarps.application.services.TtlCache
import dev.mizarc.waystonewarps.interaction.utils.ActionThrottle
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** TtlCache and ActionThrottle (the rule behind MenuThrottle) under many threads, with an injected clock. */
class CacheThrottleConcurrencyTest {
    @Test fun onlyOneThreadWinsTheSameActionAtTheSameTime() {
        repeat(50 * repeatFactor) {
            val throttle = ActionThrottle(FakeClock()::read)
            val player = UUID.randomUUID()
            val wins = AtomicInteger()
            runConcurrently(8) { if (throttle.tryAcquire(player, "teleport", 1_000L)) wins.incrementAndGet() }
            assertEquals(1, wins.get(), "exactly one of 8 simultaneous clicks may pass")
        }
    }

    @Test fun theCooldownEndsExactlyOnTheLastMillisecond() {
        val clock = FakeClock()
        val throttle = ActionThrottle(clock::read)
        val player = UUID.randomUUID()
        assertTrue(throttle.tryAcquire(player, "a", 1_000L))
        clock.advance(999)
        assertFalse(throttle.tryAcquire(player, "a", 1_000L))
        clock.advance(1)
        assertTrue(throttle.tryAcquire(player, "a", 1_000L))
    }

    @Test fun eachPlayerAndActionHasItsOwnTimer() {
        val throttle = ActionThrottle(FakeClock()::read)
        val players = List(40) { UUID.randomUUID() }
        val wins = AtomicInteger()
        runConcurrently(4) { for (p in players) for (action in listOf("a", "b")) if (throttle.tryAcquire(p, action, 5_000L)) wins.incrementAndGet() }
        assertEquals(players.size * 2, wins.get(), "one pass per player and action, whatever the thread")
    }

    @Test fun aCooldownOfZeroOrLessAlwaysAllowsAndRemembersNothing() {
        val throttle = ActionThrottle(FakeClock()::read)
        val player = UUID.randomUUID()
        val wins = AtomicInteger()
        runConcurrently(4) { repeat(100) { if (throttle.tryAcquire(player, "a", 0L)) wins.incrementAndGet() } }
        assertEquals(400, wins.get())
        assertTrue(throttle.tryAcquire(player, "a", -5L))
        assertTrue(throttle.tryAcquire(player, "a", 1_000L), "a zero cooldown must not have started a pause")
    }

    @Test fun manyPlayersCanBeThrottledAtOnceWithoutErrors() {
        val clock = FakeClock()
        val throttle = ActionThrottle(clock::read)
        runConcurrently(6) { i ->
            repeat(1_000 * repeatFactor) { throttle.tryAcquire(UUID(i.toLong(), it.toLong()), "x", 100L); if (it % 250 == 0) clock.advance(4_000_000L) }
        }
    }

    @Test fun cacheOvershootsItsSizeByAtMostTheThreadCount() {
        // DECISION: the size check and the insert are two steps, so racing puts can pass the check together.
        val threads = 8
        val cache = TtlCache<Int, Int>(10_000L, 50, FakeClock()::read)
        runConcurrently(threads) { i -> repeat(1_000 * repeatFactor) { cache.put(i * 100_000 + it, it) } }
        assertTrue(cache.size() <= 50 + threads, "size ${cache.size()} is more than 50 + $threads")
    }

    @Test fun cacheOnlyEverReturnsValuesThatWerePut() {
        val cache = TtlCache<String, Int>(10_000L, 100, FakeClock()::read)
        runConcurrently(6) { i ->
            repeat(2_000 * repeatFactor) {
                cache.put("k${it % 20}", i)
                val seen = cache.peek("k${(it + 3) % 20}")
                assertTrue(seen == null || seen in 0..5, "peek returned $seen")
            }
        }
    }

    @Test fun cacheEntriesExpireTogetherAtExactlyTheTtl() {
        val clock = FakeClock()
        val cache = TtlCache<Int, Int>(1_000L, 1_000, clock::read)
        runConcurrently(4) { i -> repeat(100) { cache.put(i * 1_000 + it, it) } }
        clock.advance(1_000)
        for (key in 0 until 4_000) assertNull(cache.peek(key), "key $key must be expired at exactly the ttl")
    }

    @Test fun getOrComputeAlwaysGivesAValueAndCachesIt() {
        val cache = TtlCache<Int, Int>(10_000L, 100, FakeClock()::read)
        runConcurrently(8) { repeat(500 * repeatFactor) { n -> assertEquals(n % 10 * 2, cache.getOrCompute(n % 10) { (n % 10) * 2 }) } }
        for (k in 0 until 10) assertEquals(k * 2, cache.peek(k))
    }
}
