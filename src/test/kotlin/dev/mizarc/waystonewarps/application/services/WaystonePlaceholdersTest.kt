package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.application.TestWaystoneStats
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WaystonePlaceholdersTest {
    private val id = UUID.randomUUID()
    private val stats = TestWaystoneStats()
    private val ph = WaystonePlaceholders(stats)

    @Test fun playerNumbers() {
        stats.owned[id] = 3
        stats.limits[id] = 10
        stats.discovered[id] = 7
        stats.teleports[id] = 42L
        assertEquals("3", ph.resolve(id, "owned"))
        assertEquals("10", ph.resolve(id, "limit"))
        assertEquals("7", ph.resolve(id, "owned_remaining"))
        assertEquals("7", ph.resolve(id, "discovered"))
        assertEquals("42", ph.resolve(id, "teleports"))
    }

    @Test fun unlimitedAndCase() {
        stats.limits[id] = -1
        assertEquals("unlimited", ph.resolve(id, "LIMIT"))
        assertEquals("unlimited", ph.resolve(id, "Owned_Remaining"))
        stats.limits[id] = Int.MAX_VALUE
        assertEquals("unlimited", ph.resolve(id, "limit"))
    }

    @Test fun mostUsedEmptyWhenNone() {
        assertEquals("", ph.resolve(id, "most_used"))
        stats.mostUsed[id] = "Home"
        assertEquals("Home", ph.resolve(id, "most_used"))
    }

    @Test fun nullPlayerGivesEmptyForPlayerParams() {
        for (p in listOf("owned", "limit", "owned_remaining", "discovered", "teleports", "most_used"))
            assertEquals("", ph.resolve(null, p), p)
    }

    @Test fun globalsAndUnknown() {
        assertEquals("0", ph.resolve(null, "total"))
        assertEquals("0", ph.resolve(null, "total_teleports"))
        assertNull(ph.resolve(id, "nope"))
        assertNull(ph.resolve(null, ""))
    }
}
