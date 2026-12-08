package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkinCatalogTest {
    private fun skin(key: String, pack: String, cost: SkinCost = SkinCost.self("STONE")) =
        Skin(key, pack, null, List(5) { "STONE" }, "STONE", cost)
    private fun pack(id: String, vararg skins: Skin) = SkinPack(id, id, "", "STONE", skins.toList())

    @Test
    fun duplicateKeysKeepFirstAndWarn() {
        val w = mutableListOf<String>()
        val c = SkinCatalog.build(listOf(pack("a", skin("X", "a"), skin("Y", "a")), pack("b", skin("X", "b"), skin("Z", "b"))), { w += it })
        assertEquals(listOf("X", "Y", "Z"), c.skins.map { it.key })
        assertEquals("a", c.get("X")!!.packId)
        assertEquals(1, w.size)
    }

    @Test
    fun emptiedAndRepeatedPacksAreDropped() {
        val w = mutableListOf<String>()
        val c = SkinCatalog.build(listOf(pack("a", skin("X", "a")), pack("a", skin("Q", "a")), pack("b", skin("X", "b"))), { w += it })
        assertEquals(listOf("a"), c.packs.map { it.id })
        assertEquals(3, w.size)
    }

    @Test
    fun lookupByKeyAndSelfBlock() {
        val paid = skin("P", "a", SkinCost(SkinCostType.ITEM, "minecraft:oak_log", 1.0))
        val c = SkinCatalog(listOf(pack("a", paid, skin("S", "a"))))
        assertEquals("S", c.selfSkinForBlock("stone")!!.key)
        assertNull(c.selfSkinForBlock("OAK_LOG"))
        assertNull(c.get("nope"))
        assertNull(c.get(null))
        assertTrue(SkinCatalog.EMPTY.skins.isEmpty())
    }

    @Test
    fun creationSkinSkipsMenuOnlyCosts() {
        val paid = skin("P", "a", SkinCost(SkinCostType.XP_LEVELS, null, 5.0))
        val c = SkinCatalog(listOf(pack("a", paid, skin("F", "a", SkinCost.FREE))))
        assertEquals("F", c.creationSkinForBase("stone")!!.key)
        assertNull(c.creationSkinForBase("OAK_LOG"))
    }

    @Test
    fun withCostGivesEverySkinTheOnePriceAndKeepsEverythingElse() {
        val paid = skin("P", "a", SkinCost(SkinCostType.ITEM, "minecraft:oak_log", 3.0))
        val diamond = SkinCost(SkinCostType.ITEM, "minecraft:diamond", 1.0)
        val c = SkinCatalog(listOf(pack("a", paid, skin("S", "a")))).withCost(diamond)
        assertEquals(listOf("P", "S"), c.skins.map { it.key })
        assertTrue(c.skins.all { it.cost == diamond })
        assertEquals(paid.blocks, c.get("P")!!.blocks)
        assertEquals(paid.icon, c.get("P")!!.icon)
        assertNull(c.selfSkinForBlock("STONE")) // nothing is SELF any more: slab lookups use the base catalog
    }

    @Test
    fun creationUsesTheMainBlockOnlyWhenTheSkinHasAMainSlot() {
        val old = Skin("OLD", "a", null, listOf("A", "B", "C", "D", "E"), "A", SkinCost.self("A"))
        val main = Skin("MAIN", "a", null, listOf("A", "B", "C", "D", "E"), "B", SkinCost.self("B"), mainSlot = 1)
        val c = SkinCatalog(listOf(pack("a", old, main)))
        assertEquals("OLD", c.creationSkinForBase("C")!!.key) // third block, as before
        assertEquals("MAIN", c.creationSkinForBase("b")!!.key)
        assertNull(c.creationSkinForBase("A"))
        assertEquals("A", old.ownBlock)
        assertEquals("B", main.ownBlock)
    }
}
