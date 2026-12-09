package dev.mizarc.waystonewarps.infrastructure.persistence.safety

import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Big databases: counted by statements, never by milliseconds. */
class ScaleTest {
    @Test
    fun loadingTenThousandWaystonesAndAHundredThousandDiscoveriesReadsTheDatabaseAFixedNumberOfTimes() {
        val small = CountingDb().use { s ->
            s.bulkLoad(100, 10)
            s.reads = 0
            WarpRepositorySQLite(s)
            DiscoveryRepositorySQLite(s)
            s.reads
        }
        CountingDb().use { s ->
            s.bulkLoad(10_000, 10)
            s.reads = 0
            val warps = WarpRepositorySQLite(s)
            val discoveries = DiscoveryRepositorySQLite(s)
            assertEquals(small, s.reads, "start-up reads grew with the number of rows")
            assertTrue(s.reads <= 4, "start-up read the database ${s.reads} times")
            assertEquals(10_000, warps.getAll().size)
            assertEquals(100_000, discoveries.count())
        }
    }

    @Test
    fun lookupsByChunkOwnerAndNameNeverTouchTheDatabaseWithTenThousandWaystones() {
        CountingDb().use { s ->
            s.bulkLoad(10_000, 0)
            val warps = WarpRepositorySQLite(s)
            s.reads = 0
            s.writes = 0
            for (round in 0 until 200 * repeatFactor()) {
                val i = (round * 37) % 10_000
                assertEquals(listOf(s.warpId(i)), warps.getByChunk(s.world, i % 100, i / 100).map { it.id }, "chunk of waystone $i")
                assertEquals(100, warps.getByPlayer(s.player(i % 100)).size, "owner of waystone $i")
                assertEquals(s.warpId(i), warps.getByName(s.player(i % 100), "w$i")?.id, "name w$i")
            }
            assertEquals(0, s.reads + s.writes, "a lookup went to the database")
        }
    }

    @Test
    fun cleaningOrphansOnAHugeDatabaseUsesTheSameFewStatementsAsOnASmallOne() {
        fun statements(waystones: Int, orphans: Int): Int = CountingDb().use { s ->
            s.bulkLoad(waystones, 10)
            s.bulkOrphans(orphans)
            s.reads = 0
            s.writes = 0
            s.sanitizeOrphans()
            assertEquals(waystones * 10, s.rows(s.connection.tables.discoveries), "only the orphans may go ($waystones waystones)")
            s.reads + s.writes
        }
        val small = statements(100, 20)
        val big = statements(10_000, 5_000)
        assertEquals(small, big, "the statement count grew with the data")
        assertTrue(big <= 8, "one count and seven clean-up statements are expected, got $big")
    }
}
