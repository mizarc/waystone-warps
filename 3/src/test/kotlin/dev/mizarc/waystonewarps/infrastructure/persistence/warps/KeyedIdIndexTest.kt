package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeyedIdIndexTest {
    @Test
    fun `finds every id filed under a key`() {
        val index = KeyedIdIndex<String>()
        val a = UUID.randomUUID(); val b = UUID.randomUUID(); val c = UUID.randomUUID()
        index.put(a, "x"); index.put(b, "x"); index.put(c, "y")
        assertEquals(setOf(a, b), index.idsOf("x").toSet())
        assertEquals(setOf(c), index.idsOf("y").toSet())
        assertTrue(index.idsOf("none").isEmpty())
    }

    @Test
    fun `filing an id under a new key moves it`() {
        val index = KeyedIdIndex<String>()
        val id = UUID.randomUUID()
        index.put(id, "old")
        index.put(id, "new")
        assertTrue(index.idsOf("old").isEmpty())
        assertEquals(setOf(id), index.idsOf("new").toSet())
    }

    @Test
    fun `filing an id twice under the same key keeps it once`() {
        val index = KeyedIdIndex<String>()
        val id = UUID.randomUUID()
        index.put(id, "x"); index.put(id, "x")
        assertEquals(listOf(id), index.idsOf("x").toList())
    }

    @Test
    fun `removing an id forgets it and leaves the others`() {
        val index = KeyedIdIndex<String>()
        val a = UUID.randomUUID(); val b = UUID.randomUUID()
        index.put(a, "x"); index.put(b, "x")
        index.remove(a)
        assertEquals(setOf(b), index.idsOf("x").toSet())
        index.remove(b)
        assertTrue(index.idsOf("x").isEmpty())
        index.remove(UUID.randomUUID()) // an id that was never filed is ignored
    }
}
