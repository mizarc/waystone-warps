package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkinPackParserTest {
    private val blocks = setOf("STONE", "STONE_BRICKS", "LODESTONE", "STONE_SLAB", "OAK_LOG")
    private val parser = SkinPackParser({ it in blocks }, { it in blocks || it == "DIAMOND" })
    private val five = listOf("stone", "minecraft:lodestone", "STONE", "Stone Bricks", "stone_slab")

    private fun parse(raw: Map<String, Any?>, warns: MutableList<String> = mutableListOf()) = parser.parse("p", raw) { warns += it }

    @Test
    fun parsesPackAndSkin() {
        val pack = parse(mapOf(
            "displayname" to "&6Fancy", "description" to "Nice", "icon" to "diamond",
            "skins" to mapOf("A" to mapOf("blocks" to five, "name" to "Alpha", "tags" to "x, y ,", "cost_type" to "ITEM", "cost" to "oak_log", "amount" to 4))
        ))!!
        assertEquals("&6Fancy", pack.displayName)
        assertEquals("DIAMOND", pack.icon)
        val skin = pack.skins.single()
        assertEquals(listOf("STONE", "LODESTONE", "STONE", "STONE_BRICKS", "STONE_SLAB"), skin.blocks)
        assertEquals("Alpha", skin.name)
        assertEquals(listOf("x", "y"), skin.tags)
        assertEquals(SkinCost(SkinCostType.ITEM, "minecraft:oak_log", 4.0), skin.cost)
        assertEquals("STONE", skin.icon)
        assertEquals("p", skin.packId)
    }

    @Test
    fun defaultsWhenOptionalFieldsMissing() {
        val pack = parse(mapOf("skins" to mapOf("A" to mapOf("blocks" to five))))!!
        assertEquals("p", pack.displayName)
        assertEquals("", pack.description)
        assertEquals("LODESTONE", pack.icon)
        assertEquals(SkinCost.self("STONE"), pack.skins.single().cost)
        assertNull(pack.skins.single().name)
    }

    @Test
    fun badSkinsAreSkippedWithWarning() {
        val w = mutableListOf<String>()
        val pack = parse(mapOf("skins" to mapOf(
            "OK" to mapOf("blocks" to five),
            "SHORT" to mapOf("blocks" to listOf("stone")),
            "BADBLOCK" to mapOf("blocks" to listOf("stone", "nope", "stone", "stone", "stone")),
            "NOTSECTION" to "x"
        )), w)!!
        assertEquals(listOf("OK"), pack.skins.map { it.key })
        assertEquals(3, w.size)
    }

    @Test
    fun invalidIconFallsBackWithWarning() {
        val w = mutableListOf<String>()
        val pack = parse(mapOf("icon" to "nope", "skins" to mapOf("A" to mapOf("blocks" to five, "icon" to "nope"))), w)!!
        assertEquals("LODESTONE", pack.icon)
        assertEquals("STONE", pack.skins.single().icon)
        assertEquals(2, w.size)
    }

    @Test
    fun packWithoutValidSkinsIsNull() {
        assertNull(parse(emptyMap()))
        assertNull(parse(mapOf("skins" to mapOf("A" to mapOf("blocks" to listOf("x"))))))
    }

    @Test
    fun unknownCostItemBecomesFree() {
        val w = mutableListOf<String>()
        val raw = { item: String -> mapOf("skins" to mapOf("A" to mapOf("blocks" to five, "cost_type" to "ITEM", "cost" to item, "amount" to 2))) }
        assertEquals(SkinCost.FREE, parse(raw("not_an_item"), w)!!.skins.single().cost)
        assertEquals(SkinCost.FREE, parse(raw("other:thing"), w)!!.skins.single().cost)
        assertEquals(2, w.size)
        assertEquals("minecraft:diamond", parse(raw("diamond"))!!.skins.single().cost.item)
    }

    @Test
    fun costWarningsCarryThrough() {
        val w = mutableListOf<String>()
        val pack = parse(mapOf("skins" to mapOf("A" to mapOf("blocks" to five, "cost_type" to "XP", "cost" to "lvl", "amount" to 3))), w)!!
        assertEquals(SkinCost.FREE, pack.skins.single().cost)
        assertTrue(w.single().startsWith("skin 'A':"))
    }

    @Test
    fun mainSlotMakesTheMainBlockTheIconAndTheSelfCost() {
        val raw = mapOf("main_slot" to "2", "skins" to mapOf("A" to mapOf("blocks" to five)))
        val skin = parse(raw)!!.skins.single()
        assertEquals(1, skin.mainSlot)
        assertEquals("LODESTONE", skin.icon)
        assertEquals(SkinCost.self("LODESTONE"), skin.cost)
        assertEquals("LODESTONE", skin.ownBlock)
    }

    @Test
    fun withoutMainSlotTheFirstBlockIsStillTheOwnBlock() {
        val skin = parse(mapOf("skins" to mapOf("A" to mapOf("blocks" to five))))!!.skins.single()
        assertNull(skin.mainSlot)
        assertEquals("STONE", skin.icon)
        assertEquals(SkinCost.self("STONE"), skin.cost)
    }

    @Test
    fun aSkinsOwnMainSlotBeatsThePacks() {
        val raw = mapOf("main_slot" to 2, "skins" to mapOf("A" to mapOf("blocks" to five, "main_slot" to 4)))
        assertEquals(3, parse(raw)!!.skins.single().mainSlot)
        assertEquals("STONE_BRICKS", parse(raw)!!.skins.single().ownBlock)
    }

    @Test
    fun aBadMainSlotIsWarnedAboutAndIgnored() {
        val w = mutableListOf<String>()
        val raw = mapOf("main_slot" to "9", "skins" to mapOf("A" to mapOf("blocks" to five, "main_slot" to "x")))
        val skin = parse(raw, w)!!.skins.single()
        assertNull(skin.mainSlot)
        assertEquals(2, w.size)
    }
}
