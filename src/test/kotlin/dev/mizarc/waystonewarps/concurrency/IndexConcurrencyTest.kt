package dev.mizarc.waystonewarps.concurrency

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.KeyedIdIndex
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpPositionIndex
import java.util.Random
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * KeyedIdIndex and WarpPositionIndex with writers that own separate ids (so the end state is known) and readers that
 * iterate the whole time. The end state must equal a plain sequential replay of the same operations.
 */
class IndexConcurrencyTest {
    private val seed = 424242L
    private val writers = 4
    private val keys = listOf("a", "b", "c", "d", "e")

    private fun keyedOps(writer: Int): List<Pair<Int, String?>> {
        val random = Random(seed + writer)
        return List(2_000 * repeatFactor) { random.nextInt(10) to if (random.nextInt(4) == 0) null else keys[random.nextInt(keys.size)] }
    }

    @Test fun keyedIndexEndsEqualToASequentialReplay() {
        val ids = List(writers) { w -> List(10) { UUID(w.toLong(), it.toLong()) } }
        val ops = List(writers) { keyedOps(it) }
        val index = KeyedIdIndex<String>()
        val left = AtomicInteger(writers)
        runConcurrently(writers + 2) { i ->
            if (i < writers) {
                for ((slot, key) in ops[i]) if (key == null) index.remove(ids[i][slot]) else index.put(ids[i][slot], key)
                left.decrementAndGet()
            } else {
                while (left.get() > 0) for (k in keys) for (id in index.idsOf(k)) id.hashCode()
            }
        }
        val expected = HashMap<UUID, String>()
        for (w in 0 until writers) for ((slot, key) in ops[w]) if (key == null) expected.remove(ids[w][slot]) else expected[ids[w][slot]] = key
        for (k in keys) assertEquals(expected.filterValues { it == k }.keys, index.idsOf(k), "ids under '$k' (seed $seed)")
        assertEquals(emptySet(), index.idsOf("unused"))
    }

    @Test fun anIdIsNeverUnderTwoKeysAtTheEnd() {
        val id = UUID.randomUUID()
        val index = KeyedIdIndex<String>()
        runConcurrently(1) { repeat(500) { index.put(id, keys[it % keys.size]) } }
        assertEquals(1, keys.count { id in index.idsOf(it) })
        index.remove(id)
        assertEquals(0, keys.count { id in index.idsOf(it) })
    }

    @Test fun positionIndexEndsEqualToASequentialReplay() {
        val world = UUID(1L, 1L)
        val slots = 12
        val ids = List(writers) { w -> List(6) { UUID(w.toLong(), 100L + it) } }
        // Each writer has its own x range, and only moves a waystone to a slot nobody of its own holds.
        val ops = List(writers) { w ->
            val random = Random(seed + 100 + w)
            val holder = arrayOfNulls<Int>(slots)
            val at = IntArray(6) { -1 }
            List(1_500 * repeatFactor) {
                val j = random.nextInt(6)
                if (at[j] >= 0 && random.nextInt(3) == 0) {
                    holder[at[j]] = null; at[j] = -1; Triple(j, -1, w)
                } else {
                    val free = (0 until slots).filter { holder[it] == null }
                    val target = free[random.nextInt(free.size)]
                    if (at[j] >= 0) holder[at[j]] = null
                    holder[target] = j; at[j] = target; Triple(j, target, w)
                }
            }
        }
        fun pos(w: Int, slot: Int) = Position3D(w * 1_000 + slot, 64, 0)
        val index = WarpPositionIndex()
        val left = AtomicInteger(writers)
        runConcurrently(writers + 2) { i ->
            if (i < writers) {
                for ((j, slot, w) in ops[i]) if (slot < 0) index.remove(ids[w][j]) else index.put(ids[w][j], world, pos(w, slot))
                left.decrementAndGet()
            } else {
                while (left.get() > 0) for (w in 0 until writers) for (s in 0 until slots) index.idAt(world, pos(w, s))
            }
        }
        for (w in 0 until writers) {
            val finalSlot = HashMap<Int, Int>()
            for ((j, slot, _) in ops[w]) if (slot < 0) finalSlot.remove(j) else finalSlot[j] = slot
            for (s in 0 until slots) {
                val owner = finalSlot.entries.firstOrNull { it.value == s }?.key?.let { ids[w][it] }
                assertEquals(owner, index.idAt(world, pos(w, s)), "writer $w slot $s (seed $seed)")
            }
        }
    }

    @Test fun anotherWorldOrBlockIsNotFound() {
        val index = WarpPositionIndex()
        val id = UUID.randomUUID()
        index.put(id, UUID(5L, 5L), Position3D(1, 2, 3))
        assertEquals(id, index.idAt(UUID(5L, 5L), Position3D(1, 2, 3)))
        assertNull(index.idAt(UUID(6L, 6L), Position3D(1, 2, 3)))
        assertNull(index.idAt(UUID(5L, 5L), Position3D(1, 2, 4)))
    }
}
