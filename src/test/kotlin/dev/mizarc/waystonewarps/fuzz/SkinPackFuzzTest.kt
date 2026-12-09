package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.domain.skins.SkinCostParser
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.skins.SkinPackParser
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Seeded random maps for SkinPackParser: random garbage never throws; structured packs only yield skins that are safe. */
class SkinPackFuzzTest {
    private val blocks = setOf("STONE", "OAK_LOG", "GLASS", "BRICKS", "SAND", "DIRT")
    private val items = blocks + setOf("DIAMOND", "EMERALD")
    private val parser = SkinPackParser({ it in blocks }, { it in items }, { it != "BAD_PARTICLE" })
    private val keys = listOf("skins", "blocks", "icon", "cost_type", "cost", "amount", "name", "tags", "displayname", "description", "arrival_sound", "departure_particle", "")

    private fun junk(random: Random, depth: Int): Any? = when (random.nextInt(if (depth > 2) 6 else 9)) {
        0 -> null
        1 -> random.nextInt(50)
        2 -> random.nextDouble() * 100
        3 -> randomText(random, HOSTILE, 10)
        4 -> random.nextBoolean()
        5 -> keys[random.nextInt(keys.size)]
        6 -> List(random.nextInt(7)) { junk(random, depth + 1) }
        else -> LinkedHashMap<Any?, Any?>().also { m ->
            repeat(random.nextInt(5)) { m[if (random.nextInt(8) == 0) junk(random, 3) else keys[random.nextInt(keys.size)]] = junk(random, depth + 1) }
        }
    }

    @Test fun randomNestedMapsNeverThrowAndANullPackHasWarnedFirst() {
        forEachSeed(600) { random, seed ->
            val raw = LinkedHashMap<Any?, Any?>()
            repeat(random.nextInt(6)) { raw[keys[random.nextInt(keys.size)]] = junk(random, 0) }
            if (random.nextBoolean()) raw["skins"] = LinkedHashMap<Any?, Any?>().also { m -> repeat(random.nextInt(4)) { m[junk(random, 2)] = junk(random, 1) } }
            val warned = ArrayList<String>()
            val pack = parser.parse("fuzz", raw) { warned += it }
            if (pack == null) assertTrue(warned.isNotEmpty(), "null pack without a warning: seed=$seed raw=${raw.toString().escaped()}")
            else assertTrue(pack.skins.isNotEmpty(), "pack without skins: seed=$seed")
        }
    }

    private fun blockName(random: Random) = if (random.nextInt(9) == 0) listOf("AIR", "", "stone bricks", "minecraft:", "x")[random.nextInt(5)] else
        listOf("stone", "OAK_LOG", "minecraft:Glass", "BRICKS", "sand", "Dirt")[random.nextInt(6)]

    private fun entry(random: Random): Map<String, Any?> {
        val m = LinkedHashMap<String, Any?>()
        m["blocks"] = List(if (random.nextInt(12) == 0) 4 else 5) { blockName(random) }
        if (random.nextBoolean()) m["icon"] = listOf("diamond", "NOPE", "minecraft:Emerald", "")[random.nextInt(4)]
        if (random.nextBoolean()) m["cost_type"] = listOf("ITEM", "xp", "MONEY", "SELF", "FREE", "huh", "")[random.nextInt(7)]
        if (random.nextBoolean()) m["cost"] = listOf("diamond", "minecraft:emerald", "oak_log", "mod:thing", "level", "experience", "NOPE", "")[random.nextInt(8)]
        if (random.nextBoolean()) m["amount"] = listOf<Any>(1, 5, 2.5, 0, -3, "7", "x", 1e30)[random.nextInt(8)]
        if (random.nextBoolean()) m["tags"] = listOf(listOf("a", " ", "b"), "x, y,,z", 5)[random.nextInt(3)]
        if (random.nextBoolean()) m["arrival_sound"] = listOf("block.amethyst_block.chime", "ENTITY_X", "mod:snd", "")[random.nextInt(4)]
        if (random.nextBoolean()) m["departure_particle"] = listOf("end_rod", "minecraft:End Rod", "BAD_PARTICLE", "")[random.nextInt(4)]
        return m
    }

    private fun checkPack(pack: SkinPack, input: String) {
        assertTrue(pack.skins.isNotEmpty() && (pack.icon in items || pack.icon == SkinPackParser.DEFAULT_PACK_ICON), "pack: $input")
        for (s in pack.skins) {
            val ctx = "skin ${s.key}: $input"
            assertEquals(SkinPackParser.BLOCK_COUNT, s.blocks.size, ctx)
            assertTrue(s.blocks.all { it in blocks }, "bad block $ctx")
            assertEquals(s.blocks[1], s.ownBlock, ctx)
            assertTrue(s.icon in items, "icon ${s.icon} $ctx")
            assertTrue(s.tags.none { it.isBlank() }, "blank tag $ctx")
            val c = s.cost
            when (c.type) {
                SkinCostType.ITEM -> assertTrue(c.item!!.startsWith("minecraft:") && SkinCostParser.materialOf(c.item) in items, "item cost ${c.item} $ctx")
                SkinCostType.SELF -> assertTrue(c.item == s.ownBlock || c.item in items, "self cost ${c.item} $ctx")
                SkinCostType.XP_LEVELS, SkinCostType.XP_POINTS -> assertTrue(c.amount >= 1.0 && c.amount == Math.rint(c.amount), "xp ${c.amount} $ctx")
                SkinCostType.MONEY -> assertTrue(c.amount > 0.0 && c.amount.isFinite(), "money ${c.amount} $ctx")
                SkinCostType.FREE -> assertEquals(0.0, c.amount, ctx)
            }
        }
    }

    @Test fun structuredPacksOnlyYieldSkinsWithFiveRealBlocksAndASafeCost() {
        for (seed in fuzzSeeds) {
            val random = Random(seed); var good = 0
            repeat(200 * fuzzRepeat) {
                val skins = LinkedHashMap<String, Any?>()
                repeat(1 + random.nextInt(4)) { skins["skin${it}"] = if (random.nextInt(15) == 0) "not a map" else entry(random) }
                val raw = mapOf("skins" to skins, "icon" to listOf("diamond", "NOPE", null)[random.nextInt(3)], "displayname" to " Pack ")
                val pack = parser.parse("fuzz", raw)
                if (pack != null) { good++; checkPack(pack, "seed=$seed raw=$raw") }
            }
            assertTrue(good > 0, "no pack ever parsed, the generator is vacuous: seed=$seed")
        }
    }
}
