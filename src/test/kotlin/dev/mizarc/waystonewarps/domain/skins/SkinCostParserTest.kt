package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkinCostParserTest {
    private fun parse(type: String?, cost: String? = null, amount: Any? = null, warns: MutableList<String> = mutableListOf()) =
        SkinCostParser.parse(type, cost, amount, "STONE_BRICKS") { warns += it }

    @Test
    fun missingOrSelfIsSelfWithOwnBlock() {
        assertEquals(SkinCost.self("STONE_BRICKS"), parse(null))
        assertEquals(SkinCost.self("STONE_BRICKS"), parse(" self "))
        assertTrue(!parse(null).menuOnly)
    }

    @Test
    fun selfCanNameAnotherBlockInCost() {
        assertEquals(SkinCost.self("OAK_LOG"), parse("SELF", "oak_log"))
        assertEquals(SkinCost.self("OAK_LOG"), parse(null, "minecraft:oak_log"))
        assertEquals(SkinCost.self("STONE_BRICKS"), parse("SELF", " "))
    }

    @Test
    fun materialOfNamespacedItem() {
        assertEquals("OAK_LOG", SkinCostParser.materialOf("minecraft:oak_log"))
        assertNull(SkinCostParser.materialOf("other:oak_log"))
        assertNull(SkinCostParser.materialOf(null))
    }

    @Test
    fun freeIsFree() {
        assertEquals(SkinCost.FREE, parse("FREE", amount = 5))
    }

    @Test
    fun missingOrNonPositiveAmountIsFree() {
        assertEquals(SkinCost.FREE, parse("ITEM", "oak_log"))
        assertEquals(SkinCost.FREE, parse("ITEM", "oak_log", 0))
        assertEquals(SkinCost.FREE, parse("MONEY", amount = -3))
        assertEquals(SkinCost.FREE, parse("XP", amount = "abc"))
    }

    @Test
    fun itemIdIsNormalised() {
        val a = parse("item", "Oak_Log", 3)
        assertEquals(SkinCostType.ITEM, a.type)
        assertEquals("minecraft:oak_log", a.item)
        assertEquals(3.0, a.amount)
        assertEquals("minecraft:oak_log", parse("ITEM", "minecraft:oak_log", "2").item)
        assertTrue(a.menuOnly)
    }

    @Test
    fun itemWithoutIdWarnsAndIsFree() {
        val w = mutableListOf<String>()
        assertEquals(SkinCost.FREE, parse("ITEM", null, 1, w))
        assertEquals(SkinCost.FREE, parse("ITEM", "bad id!", 1, w))
        assertEquals(2, w.size)
    }

    @Test
    fun xpDefaultsToLevels() {
        assertEquals(SkinCostType.XP_LEVELS, parse("XP", null, 5).type)
        assertEquals(SkinCostType.XP_LEVELS, parse("XP", "level", 5).type)
        assertEquals(SkinCostType.XP_POINTS, parse("XP", "Experience", 30).type)
        assertNull(parse("XP", null, 5).item)
    }

    @Test
    fun xpTypoWarnsAndIsFree() {
        val w = mutableListOf<String>()
        assertEquals(SkinCost.FREE, parse("XP", "lvl", 5, w))
        assertEquals(1, w.size)
    }

    @Test
    fun moneyIgnoresCostAndKeepsFraction() {
        val m = parse("MONEY", "ignored", 2.5)
        assertEquals(SkinCostType.MONEY, m.type)
        assertEquals(2.5, m.amount)
    }

    @Test
    fun fractionalWholeAmountsRoundAndWarn() {
        val w = mutableListOf<String>()
        assertEquals(3.0, parse("ITEM", "diamond", 2.6, w).amount)
        assertEquals(1, w.size)
    }

    @Test
    fun unknownTypeWarnsAndIsFree() {
        val w = mutableListOf<String>()
        assertEquals(SkinCost.FREE, parse("DIAMONDS", amount = 1, warns = w))
        assertEquals(1, w.size)
    }

    // ----- skins_global_price -----

    private fun price(enabled: Boolean = true, type: String? = null, cost: String? = null, amount: Any? = null,
                      known: Set<String> = setOf("DIAMOND"), warns: MutableList<String> = mutableListOf()) =
        SkinCostParser.parseAllPrice(enabled, type, cost, amount, { it in known }) { warns += it }

    @Test
    fun allPriceIsNullWhenOffEvenWithGoodValues() {
        assertNull(price(enabled = false, type = "ITEM", cost = "DIAMOND", amount = 1))
    }

    @Test
    fun allPriceReadsItemXpMoneyAndFree() {
        assertEquals(SkinCost(SkinCostType.ITEM, "minecraft:diamond", 2.0), price(type = "item", cost = "diamond", amount = 2))
        assertEquals(SkinCost(SkinCostType.XP_LEVELS, null, 5.0), price(type = "XP", cost = "level", amount = "5"))
        assertEquals(SkinCost(SkinCostType.XP_POINTS, null, 30.0), price(type = "XP", cost = "experience", amount = 30))
        assertEquals(SkinCost(SkinCostType.MONEY, null, 12.5), price(type = "MONEY", amount = 12.5))
        assertEquals(SkinCost.FREE, price(type = "FREE"))
    }

    @Test
    fun anUnusableAllPriceIsNullSoThePackPricesStayAndNeverFree() {
        val warns = mutableListOf<String>()
        assertNull(price(type = "SELF", warns = warns))
        assertNull(price(type = null, warns = warns))
        assertNull(price(type = "ITEM", cost = "DIAMOND", amount = 0, warns = warns))
        assertNull(price(type = "ITEM", cost = null, amount = 1, warns = warns))
        assertNull(price(type = "XP", cost = "hearts", amount = 1, warns = warns))
        assertNull(price(type = "ITEM", cost = "DIRT", amount = 1, warns = warns)) // not in `known`
        assertNull(price(type = "ITEM", cost = "other:thing", amount = 1, warns = warns))
        assertEquals(7, warns.size)
    }
}
