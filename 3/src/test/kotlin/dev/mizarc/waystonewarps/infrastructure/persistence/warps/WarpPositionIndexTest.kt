package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WarpPositionIndexTest {
    private val world = UUID.randomUUID()
    private val otherWorld = UUID.randomUUID()

    @Test
    fun `finds a waystone only in its own world and block`() {
        val index = WarpPositionIndex()
        val id = UUID.randomUUID()
        index.put(id, world, Position3D(1, 64, 2))
        assertEquals(id, index.idAt(world, Position3D(1, 64, 2)))
        assertNull(index.idAt(otherWorld, Position3D(1, 64, 2)))
        assertNull(index.idAt(world, Position3D(1, 65, 2)))
    }

    @Test
    fun `moving a waystone frees its old block`() {
        val index = WarpPositionIndex()
        val id = UUID.randomUUID()
        index.put(id, world, Position3D(1, 64, 2))
        index.put(id, otherWorld, Position3D(10, 70, 20))
        assertNull(index.idAt(world, Position3D(1, 64, 2)))
        assertEquals(id, index.idAt(otherWorld, Position3D(10, 70, 20)))
    }

    @Test
    fun `putting the same position again changes nothing`() {
        val index = WarpPositionIndex()
        val id = UUID.randomUUID()
        index.put(id, world, Position3D(1, 64, 2))
        index.put(id, world, Position3D(1, 64, 2))
        assertEquals(id, index.idAt(world, Position3D(1, 64, 2)))
        index.remove(id)
        assertNull(index.idAt(world, Position3D(1, 64, 2)))
    }

    @Test
    fun `removing forgets the waystone and unknown ids are ignored`() {
        val index = WarpPositionIndex()
        val id = UUID.randomUUID()
        index.put(id, world, Position3D(0, 0, 0))
        index.remove(UUID.randomUUID())
        index.remove(id)
        index.remove(id)
        assertNull(index.idAt(world, Position3D(0, 0, 0)))
    }

    @Test
    fun `two waystones on one block hand it over when the first is removed`() {
        val index = WarpPositionIndex()
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        index.put(first, world, Position3D(5, 5, 5))
        index.put(second, world, Position3D(5, 5, 5))
        assertEquals(second, index.idAt(world, Position3D(5, 5, 5)))
        index.remove(second)
        assertEquals(first, index.idAt(world, Position3D(5, 5, 5)))
        index.remove(first)
        assertNull(index.idAt(world, Position3D(5, 5, 5)))
    }

    @Test
    fun `moving the shadowed waystone away does not disturb the one on the block`() {
        val index = WarpPositionIndex()
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        index.put(first, world, Position3D(5, 5, 5))
        index.put(second, world, Position3D(5, 5, 5))
        index.put(first, world, Position3D(9, 9, 9))
        assertEquals(second, index.idAt(world, Position3D(5, 5, 5)))
        assertEquals(first, index.idAt(world, Position3D(9, 9, 9)))
    }
}
