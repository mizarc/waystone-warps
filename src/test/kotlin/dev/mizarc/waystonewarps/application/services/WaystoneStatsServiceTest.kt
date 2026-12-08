package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaystoneStatsServiceTest {
    private class FakeUsage : UsageStats {
        override val enabled = true
        val warpCounts = mutableMapOf<UUID, Long>()
        val playerCounts = mutableMapOf<UUID, Long>()
        val playerLast = mutableMapOf<UUID, Instant>()
        val pairCounts = mutableMapOf<Pair<UUID, UUID>, Long>()
        override fun playerWarpTeleports(playerId: UUID, warpId: UUID) = pairCounts[playerId to warpId] ?: 0L
        override fun record(warpId: UUID, playerId: UUID, now: Instant) {}
        override fun teleportsOf(warpId: UUID) = warpCounts[warpId] ?: 0L
        override fun lastUsedOf(warpId: UUID): Instant? = null
        override fun playerTeleports(playerId: UUID) = playerCounts[playerId] ?: 0L
        override fun playerLastUsed(playerId: UUID): Instant? = playerLast[playerId]
        override fun topWarps(count: Int) = emptyList<UsageEntry>()
        override fun topPlayers(count: Int) =
            playerCounts.entries.sortedByDescending { it.value }.take(count).map { UsageEntry(it.key, it.value, null) }
        override fun totalTeleports() = playerCounts.values.sum()
    }

    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val usage = FakeUsage()
    private var now = 1_000_000L
    private var primary = true
    private var providerCalls = 0
    private var providerLimit = 5
    private var configDefault = 3
    private val alice = UUID.randomUUID()
    private val bob = UUID.randomUUID()

    private fun stats() = WaystoneStatsService(
        repo, discoveries, usage,
        limitProvider = { providerCalls++; providerLimit },
        defaultLimit = { configDefault },
        nameOf = { if (it == alice) "Alice" else if (it == bob) "Bob" else "?" },
        worldNameOf = { "world" },
        isPrimaryThread = { primary },
        clock = { now }
    )

    private fun add(owner: UUID, name: String, access: WarpAccess = WarpAccess.PUBLIC, teleports: Long = 0): UUID {
        val warp = testWarp(owner, name).also { it.accessLevel = access }
        repo.add(warp)
        if (teleports > 0) usage.warpCounts[warp.id] = teleports
        return warp.id
    }

    @Test
    fun ownedRemainingAndTotalsCountTheRepositories() {
        add(alice, "a1"); add(alice, "a2"); add(bob, "b1")
        discoveries.add(Discovery(UUID.randomUUID(), alice, Instant.now()))
        val s = stats()
        assertEquals(2, s.ownedBy(alice))
        assertEquals(3, s.totalWaystones())
        assertEquals(1, s.discoveredBy(alice))
        assertEquals(0, s.discoveredBy(bob))
        assertEquals(3, s.remainingFor(alice))   // limit 5 - owned 2
    }

    @Test
    fun remainingNeverGoesBelowZeroAndUnlimitedIsMinusOne() {
        add(alice, "a1"); add(alice, "a2")
        providerLimit = 1
        assertEquals(0, stats().remainingFor(alice))
        providerLimit = Int.MAX_VALUE
        val s = stats()
        assertEquals(-1, s.limitFor(alice))
        assertEquals(-1, s.remainingFor(alice))
        providerLimit = -1
        assertEquals(-1, stats().limitFor(alice))
    }

    @Test
    fun limitIsCachedForFiveSeconds() {
        val s = stats()
        assertEquals(5, s.limitFor(alice))
        providerLimit = 9
        now += 4_000
        assertEquals(5, s.limitFor(alice))
        assertEquals(1, providerCalls)
        now += 2_000
        assertEquals(9, s.limitFor(alice))
        assertEquals(2, providerCalls)
    }

    @Test
    fun offThreadNeverCallsTheProviderAndFallsBackToTheCacheThenTheDefault() {
        val s = stats()
        primary = false
        assertEquals(3, s.limitFor(alice))       // never read: config default
        assertEquals(0, providerCalls)
        primary = true
        s.limitFor(alice)                          // warms the cache with 5
        primary = false
        assertEquals(5, s.limitFor(alice))
        assertEquals(5, s.limitCached(alice))
        assertEquals(1, providerCalls)
    }

    @Test
    fun unlimitedConfigDefaultIsNormalised() {
        configDefault = Int.MAX_VALUE
        assertEquals(-1, stats().limitCached(alice))
    }

    @Test
    fun playerWarpTeleportsFollowTheUsagePairCounters() {
        val warpId = UUID.randomUUID()
        usage.pairCounts[alice to warpId] = 5_000_000_000L
        val s = stats()
        assertEquals(5_000_000_000L, s.playerWarpTeleports(alice, warpId))
        assertEquals(0, s.playerWarpTeleports(bob, warpId))
    }

    @Test
    fun teleportsAndLastUseComeFromTheUsageCounters() {
        usage.playerCounts[alice] = 7
        usage.playerLast[alice] = Instant.ofEpochMilli(12_345)
        val s = stats()
        assertEquals(7, s.teleportsBy(alice))
        assertEquals(12_345, s.lastUseBy(alice))
        assertEquals(0, s.lastUseBy(bob))
        assertEquals(7, s.totalTeleports())
    }

    @Test
    fun countByAccessAlwaysHasAllThreeKeys() {
        add(alice, "a", WarpAccess.PRIVATE); add(alice, "b", WarpAccess.PRIVATE); add(bob, "c", WarpAccess.GLOBAL)
        assertEquals(mapOf("PRIVATE" to 2, "PUBLIC" to 0, "GLOBAL" to 1), stats().countByAccess())
    }

    @Test
    fun topUsedIsSortedSkipsUnusedAndPublicOnlyDropsPrivate() {
        add(alice, "low", teleports = 2)
        add(alice, "secret", WarpAccess.PRIVATE, teleports = 50)
        add(bob, "high", WarpAccess.GLOBAL, teleports = 10)
        add(bob, "never")
        val s = stats()
        assertEquals(listOf("secret", "high", "low"), s.topUsed(10).map { it.name })
        assertEquals(listOf("high", "low"), s.topUsed(10, publicOnly = true).map { it.name })
        assertEquals("Bob", s.topUsed(1, publicOnly = true).single().owner)
        assertEquals("world", s.topUsed(1).single().world)
        assertEquals(0, s.topUsed(0).size)
    }

    @Test
    fun topListsAreASnapshotForSixtySeconds() {
        add(alice, "one", teleports = 1)
        val s = stats()
        assertEquals(1, s.topUsed(10).size)
        add(alice, "two", teleports = 5)
        now += 59_000
        assertEquals(1, s.topUsed(10).size)
        now += 2_000
        assertEquals(listOf("two", "one"), s.topUsed(10).map { it.name })
    }

    @Test
    fun topOwnersCountWaystonesAndTopUsersCountTeleports() {
        add(alice, "a1"); add(alice, "a2"); add(bob, "b1")
        usage.playerCounts[bob] = 9
        usage.playerCounts[alice] = 4
        val s = stats()
        assertEquals(listOf("Alice" to 2L, "Bob" to 1L), s.topOwners(5).map { it.name to it.count })
        assertEquals(listOf("Bob" to 9L, "Alice" to 4L), s.topUsers(5).map { it.name to it.count })
    }

    @Test
    fun mostUsedIsTheOwnedWaystoneWithMostTeleportsOrNull() {
        add(alice, "quiet"); 
        val s = stats()
        assertNull(s.mostUsedBy(alice))          // owns one, 0 teleports
        add(alice, "busy", teleports = 8)
        add(alice, "less", teleports = 3)
        add(bob, "bobs", teleports = 99)         // not alice's, must not count
        assertEquals("busy", s.mostUsedBy(alice))
        assertNull(s.mostUsedBy(UUID.randomUUID()))
    }
}
