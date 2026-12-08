package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.TtlCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TtlCacheTest {
    private var now = 0L

    @Test fun cachesUntilTheTtlPasses() {
        val cache = TtlCache<String, Int>(5000, 10, { now })
        var calls = 0
        assertEquals(1, cache.getOrCompute("a") { ++calls })
        now = 4999
        assertEquals(1, cache.getOrCompute("a") { ++calls })
        now = 5000
        assertEquals(2, cache.getOrCompute("a") { ++calls })
    }

    @Test fun peekNeverComputes() {
        val cache = TtlCache<String, Int>(1000, 10, { now })
        assertNull(cache.peek("a"))
        cache.put("a", 7)
        assertEquals(7, cache.peek("a"))
        now = 1000
        assertNull(cache.peek("a"))
    }

    @Test fun neverGrowsPastTheBound() {
        val cache = TtlCache<Int, Int>(100000, 4, { now })
        for (i in 0 until 50) cache.put(i, i)
        assertTrue(cache.size() <= 4)
        assertEquals(49, cache.peek(49))
    }

    @Test fun expiredEntriesLeaveFirstWhenFull() {
        val cache = TtlCache<Int, Int>(100, 2, { now })
        cache.put(1, 1); cache.put(2, 2)
        now = 99; cache.put(3, 3)   // full and nothing expired yet: cleared, then 3 stored
        assertNull(cache.peek(1))
        assertEquals(3, cache.peek(3))
    }
}
