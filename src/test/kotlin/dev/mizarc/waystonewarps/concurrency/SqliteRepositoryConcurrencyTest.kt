package dev.mizarc.waystonewarps.concurrency

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.infrastructure.persistence.SqliteTestDb
import dev.mizarc.waystonewarps.infrastructure.persistence.simpleWarp
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The real SQLite warp repository: readers never throw while writers add, rename and delete; memory equals the database after. */
class SqliteRepositoryConcurrencyTest {
    private val writers = 2
    private val perWriter = 25 * repeatFactor
    private val world = UUID(1L, 1L)

    private fun batches(): List<List<Warp>> = List(writers) { w ->
        List(perWriter) { i -> simpleWarp("w$w-$i").also { it.worldId = world; it.position = Position3D(i % 16, 64, 0) } }
    }

    private fun scenario(async: Boolean) {
        SqliteTestDb().use { db ->
            val storage = db.open(asyncWrites = async)
            val repo = WarpRepositorySQLite(storage)
            val warps = batches()
            val writersLeft = AtomicInteger(writers)
            runConcurrently(writers + 2) { thread ->
                if (thread < writers) {
                    try {
                        for ((i, warp) in warps[thread].withIndex()) {
                            repo.add(warp)
                            warp.name = warp.name + "b"
                            repo.update(warp)
                            if (i % 2 == 1) repo.remove(warp.id)
                        }
                    } finally { writersLeft.decrementAndGet() }
                } else {
                    while (writersLeft.get() > 0) {
                        for (found in repo.getByChunk(world, 0, 0)) assertEquals(0, found.position.x shr 4)
                        repo.getAll()
                        repo.getByWorld(world)
                    }
                }
            }
            assertTrue(storage.writer.flush(30_000), "the writer did not finish its queue")
            val survivors = warps.flatMap { list -> list.filterIndexed { i, _ -> i % 2 == 0 } }
            assertEquals(survivors.map { it.id }.toSet(), repo.getAll().map { it.id }.toSet())
            assertEquals(survivors.size, repo.getByChunk(world, 0, 0).size)
            val reloaded = WarpRepositorySQLite(storage).getAll().associate { it.id to it.name }
            assertEquals(survivors.associate { it.id to it.name }, reloaded, "the database differs from memory")
        }
    }

    @Test fun readersNeverThrowDuringSynchronousSaves() = scenario(async = false)

    @Test fun readersNeverThrowDuringQueuedSaves() = scenario(async = true)
}
