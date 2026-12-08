package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkinSearchTest {
    private fun skin(key: String, name: String? = null, blocks: List<String> = List(5) { key }, tags: List<String> = emptyList(),
                     cost: SkinCost = SkinCost.FREE) = Skin(key, "p", name, blocks, key, cost, tags)

    private val diamond = SkinCost(SkinCostType.ITEM, "minecraft:diamond", 3.0)
    private val xpLevels = SkinCost(SkinCostType.XP_LEVELS, null, 2.0)
    private val xpPoints = SkinCost(SkinCostType.XP_POINTS, null, 30.0)

    private val smooth = skin("SMOOTH_STONE", name = "Smooth Stone", blocks = listOf("SMOOTH_STONE", "LODESTONE", "SMOOTH_STONE", "SMOOTH_STONE", "SMOOTH_STONE_SLAB"),
        cost = SkinCost.self("SMOOTH_STONE"))
    private val bricks = skin("STONE_BRICKS", name = "&6Castle Stone", tags = listOf("medieval", "grey"), cost = SkinCost.self("STONE_BRICKS"))
    private val gold = skin("GOLD", name = "Golden", blocks = listOf("GOLD_BLOCK", "LODESTONE", "GOLD_BLOCK", "GOLD_BLOCK", "GOLD_BLOCK"), cost = diamond)
    private val magic = skin("AMETHYST", name = "Amethyst", blocks = listOf("AMETHYST_BLOCK", "LODESTONE", "AMETHYST_BLOCK", "AMETHYST_BLOCK", "AMETHYST_BLOCK"),
        tags = listOf("magic", "purple"), cost = xpLevels)
    private val points = skin("COPPER", blocks = List(5) { "COPPER_BLOCK" }, cost = xpPoints)
    private val skins = listOf(smooth, bricks, gold, magic, points)

    private fun find(raw: String) = SkinSearch.searchSkins(skins, SkinSearch.parse(raw)).map { it.key }

    @Test
    fun emptyQueryKeepsEverythingInOrder() {
        assertEquals(skins.map { it.key }, find(""))
        assertEquals(skins.map { it.key }, find("   "))
    }

    @Test
    fun caseUnderscoresAndColourCodesDoNotMatter() {
        assertEquals(listOf("SMOOTH_STONE"), find("SMOOTH stone").take(1))
        assertEquals(listOf("STONE_BRICKS"), find("castle"))
        assertEquals(listOf("STONE_BRICKS"), find("&cCASTLE"))
    }

    @Test
    fun resultsAreOrderedNameThenTagsThenBlocks() {
        // "stone": two name hits first (smooth stone, castle stone), then the skins that only hold it in a block (lodestone)
        assertEquals(listOf("SMOOTH_STONE", "STONE_BRICKS", "GOLD", "AMETHYST"), find("stone"))
        // "lodestone" is a block of gold and amethyst (and smooth), none is a name or tag
        assertEquals(listOf("SMOOTH_STONE", "GOLD", "AMETHYST"), find("lodestone"))
        // "magic" only as a tag; "grey" only as a tag
        assertEquals(listOf("AMETHYST"), find("magic"))
        // a name hit sorts before a block hit: "gold" is Golden's block and "golden" its name
        assertEquals(listOf("GOLD"), find("gold"))
    }

    @Test
    fun nameBeatsTagsBeatsBlocksAcrossSkins() {
        val byBlock = skin("A", blocks = listOf("X", "RED_WOOL", "X", "X", "X"), name = "Alpha")
        val byTag = skin("B", name = "Beta", tags = listOf("red"))
        val byName = skin("C", name = "Red Castle")
        val result = SkinSearch.searchSkins(listOf(byBlock, byTag, byName), SkinSearch.parse("red")).map { it.key }
        assertEquals(listOf("C", "B", "A"), result)
    }

    @Test
    fun everyWordMustAppearInTheSameField() {
        assertEquals(listOf("SMOOTH_STONE"), find("smooth slab"))
        assertEquals(emptyList(), find("smooth castle"))
    }

    @Test
    fun costIsNeverMatchedAsText() {
        assertEquals(emptyList(), find("diamond"))
        assertEquals(emptyList(), find("free"))
        assertEquals(emptyList(), find("experience"))
        assertEquals(emptyList(), find("self"))
        assertEquals(emptyList(), find("levels"))
    }

    @Test
    fun quotedCostWordsFilterByCost() {
        assertEquals(listOf("SMOOTH_STONE", "STONE_BRICKS"), find("\"SELF\""))
        assertEquals(listOf("AMETHYST", "COPPER"), find("\"EXPERIENCE\""))
        assertEquals(emptyList(), find("\"FREE\""))
        assertEquals(listOf("SMOOTH_STONE", "STONE_BRICKS", "AMETHYST", "COPPER"), find("\"self\" \"experience\""))
    }

    @Test
    fun costFilterCombinesWithText() {
        assertEquals(listOf("STONE_BRICKS"), find("castle \"SELF\""))
        assertEquals(listOf("SMOOTH_STONE", "STONE_BRICKS"), find("stone \"SELF\""))
        assertEquals(emptyList(), find("castle \"EXPERIENCE\""))
    }

    @Test
    fun otherQuotedTextIsJustText() {
        assertEquals(find("castle"), find("\"castle\""))
        val q = SkinSearch.parse("\"castle stone\" \"FREE\"")
        assertEquals("castle stone", q.text)
        assertEquals(setOf(CostGroup.FREE), q.costGroups)
    }

    @Test
    fun strayQuoteIsIgnored() {
        assertEquals(find("castle"), find("castle \""))
    }

    @Test
    fun freeSkinsAreFoundByTheQuotedWord() {
        val free = skin("PLAIN")
        val result = SkinSearch.searchSkins(listOf(free, gold), SkinSearch.parse("\"FREE\"")).map { it.key }
        assertEquals(listOf("PLAIN"), result)
    }

    // ---- packs ----

    private val packA = SkinPack("a", "&fStone Age", "Chunky grey looks", "STONE", listOf(smooth, bricks))
    private val packB = SkinPack("b", "Shiny", "Gold and gems stone free", "GOLD_BLOCK", listOf(gold, magic))
    private val packC = SkinPack("c", "Copper Works", "", "COPPER_BLOCK", listOf(points))
    private val packs = listOf(packA, packB, packC)
    private fun findPacks(raw: String) = SkinSearch.searchPacks(packs, SkinSearch.parse(raw)).map { it.id }

    @Test
    fun packsMatchDisplayNameThenDescriptionThenTheirSkins() {
        // name hit (A), description hit (B), then a skin block/name hit would come after
        assertEquals(listOf("a", "b"), findPacks("stone"))
        assertEquals(listOf("b"), findPacks("gems"))
        assertEquals(listOf("b"), findPacks("magic"))        // a tag of one of its skins
        assertEquals(listOf("c"), findPacks("copper"))       // name of the pack
    }

    @Test
    fun packsAreFoundByTheBlocksOfTheirSkins() {
        assertEquals(listOf("a", "b"), findPacks("lodestone"))
        assertEquals(listOf("c"), findPacks("copper block"))
    }

    @Test
    fun packCostFilterKeepsPacksWithAMatchingSkin() {
        assertEquals(listOf("a"), findPacks("\"SELF\""))
        assertEquals(listOf("b", "c"), findPacks("\"EXPERIENCE\""))
        assertEquals(emptyList(), findPacks("\"FREE\""))
        assertEquals(emptyList(), findPacks("\"EXPERIENCE\" castle"))
    }

    @Test
    fun packCostIsNeverMatchedAsText() {
        assertEquals(emptyList(), findPacks("diamond"))
        // "free" is in pack B's description, so it matches as text there, and only there
        assertEquals(listOf("b"), findPacks("free"))
    }

    @Test
    fun costFilterOnlyCountsMatchingSkinsForTheTextToo() {
        // "castle" lives in pack A, but A's SELF skins are filtered out by "EXPERIENCE"
        assertTrue(findPacks("castle \"EXPERIENCE\"").isEmpty())
    }
}
