package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import dev.mizarc.waystonewarps.application.TestWaystoneStats
import dev.mizarc.waystonewarps.application.services.TopPlayer
import dev.mizarc.waystonewarps.application.services.TopWarp
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class PlanDataTest {
    private val id = UUID.randomUUID()
    private val stats = TestWaystoneStats()
    private val data = PlanData(stats, topSize = 2)

    @Test fun playerValues() {
        stats.owned[id] = 3
        stats.limits[id] = 10
        stats.discovered[id] = 7
        stats.teleports[id] = 42L
        stats.lastUse[id] = 0L
        stats.mostUsed[id] = "Home"
        assertEquals(3L, data.owned(id))
        assertEquals("10", data.limitText(id))
        assertEquals("7", data.remainingText(id))
        assertEquals(7L, data.discovered(id))
        assertEquals(42L, data.teleports(id))
        assertEquals("never", data.lastUseText(id))
        assertEquals("Home", data.mostUsedText(id))
    }

    @Test fun unlimitedAndOverLimit() {
        stats.limits[id] = -1
        assertEquals("unlimited", data.limitText(id))
        assertEquals("unlimited", data.remainingText(id))
        stats.limits[id] = Int.MAX_VALUE
        assertEquals("unlimited", data.limitText(id))
        stats.limits[id] = 2
        stats.owned[id] = 5
        assertEquals("0", data.remainingText(id))
    }

    @Test fun lastUseIsFormattedInUtc() {
        stats.lastUse[id] = 1_767_225_600_000L // 2026-01-01 00:00 UTC
        assertEquals("2026-01-01 00:00 UTC", data.lastUseText(id))
    }

    @Test fun noMostUsedPrintsNone() {
        assertEquals("none", data.mostUsedText(id))
    }

    @Test fun serverCounts() {
        stats.warps = 9
        stats.totalTeleportCount = 120L
        stats.access = mapOf("PRIVATE" to 5, "PUBLIC" to 3)
        assertEquals(9L, data.totalWaystones())
        assertEquals(120L, data.totalTeleports())
        assertEquals(5L, data.privateWaystones())
        assertEquals(3L, data.publicWaystones())
        assertEquals(0L, data.globalWaystones())
    }

    @Test fun topListsAreCappedAndTopUsedIsPublicOnly() {
        stats.topWarps = listOf(
            TopWarp("Secret", "A", "world", "PRIVATE", 99),
            TopWarp("Spawn", "B", "world", "PUBLIC", 50),
            TopWarp("Mine", "C", "nether", "GLOBAL", 40),
            TopWarp("Farm", "D", "world", "PUBLIC", 30))
        assertEquals(listOf(listOf<Any>("Spawn (B, world)", 50L), listOf<Any>("Mine (C, nether)", 40L)),
            data.topUsedRows())
        val p = UUID.randomUUID()
        stats.owners = listOf(TopPlayer(p, "Ann", 4), TopPlayer(p, "Bob", 3), TopPlayer(p, "Cy", 1))
        stats.users = listOf(TopPlayer(p, "Zed", 10))
        assertEquals(listOf(listOf<Any>("Ann", 4L), listOf<Any>("Bob", 3L)), data.topOwnerRows())
        assertEquals(listOf(listOf<Any>("Zed", 10L)), data.topUserRows())
    }

    @Test fun tablesHaveAtMostTwoColumns() { // Plan: 3+ columns = "wide" = invalid card width 18
        stats.topWarps = listOf(TopWarp("Spawn", "B", "world", "PUBLIC", 50))
        stats.owners = listOf(TopPlayer(UUID.randomUUID(), "Ann", 4))
        stats.users = listOf(TopPlayer(UUID.randomUUID(), "Zed", 10))
        (data.topUsedRows() + data.topOwnerRows() + data.topUserRows()).forEach { assertEquals(2, it.size) }
    }

    @Test fun perWarpCounterIsNeverShown() {
        val warp = UUID.randomUUID()
        stats.perWarp[id to warp] = 77L
        assertEquals(0L, data.teleports(id)) // untouched by the D7 counter
    }
}
