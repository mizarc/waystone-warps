package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostParser
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Seeded random input for SkinCostParser: never throws, never returns null, a typo is FREE, amounts stay sane. */
class SkinCostFuzzTest {
    private val types = listOf(null, "", " ", "SELF", "self", " item ", "ITEM", "xp", "XP", "MONEY", "money", "FREE", "free", "bogus", "SELF;", "\u00e4")
    private val costs = listOf(null, "", "  ", "oak_log", "minecraft:Oak_Log", "DIAMOND", "stone ", "mod:thing", "level", "Levels", "experience", "minecraft:", "x:y:z", "a b")
    private val itemOk = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

    private fun anyAmount(random: Random): Any? = when (random.nextInt(9)) {
        0 -> null
        1 -> random.nextInt(2000) - 500
        2 -> random.nextLong()
        3 -> (random.nextDouble() - 0.3) * 5000.0
        4 -> listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, -0.0, 1e300)[random.nextInt(6)]
        5 -> randomText(random, "0123456789.-+eE NaIn", 8)
        6 -> randomText(random, HOSTILE, 6)
        7 -> random.nextBoolean()
        else -> listOf(1, "x")
    }

    private fun pick(random: Random, from: List<String?>): String? =
        if (random.nextInt(4) == 0) randomText(random, HOSTILE, 12) else from[random.nextInt(from.size)]

    private fun checkShape(c: SkinCost, input: String) {
        when (c.type) {
            SkinCostType.SELF -> assertTrue(!c.item.isNullOrBlank() && c.amount == 1.0, "SELF needs a block: $input")
            SkinCostType.FREE -> assertEquals(0.0, c.amount, input)
            SkinCostType.ITEM -> {
                assertTrue(c.item != null && itemOk.matches(c.item!!), "ITEM id malformed '${c.item}': $input")
                assertTrue(c.amount >= 1.0 && c.amount == Math.rint(c.amount), "ITEM amount ${c.amount}: $input")
            }
            SkinCostType.XP_LEVELS, SkinCostType.XP_POINTS -> {
                assertNull(c.item, input)
                assertTrue(c.amount >= 1.0 && c.amount == Math.rint(c.amount), "XP amount ${c.amount}: $input")
            }
            SkinCostType.MONEY -> assertTrue(c.amount > 0.0 && c.amount.isFinite(), "MONEY amount ${c.amount}: $input")
        }
    }

    @Test fun anyInputGivesACostOfAValidShapeAndNeverThrows() {
        forEachSeed(400) { random, seed ->
            val type = pick(random, types); val cost = pick(random, costs); val amount = anyAmount(random)
            val input = "seed=$seed type=${type?.escaped()} cost=${cost?.escaped()} amount=$amount"
            val result = SkinCostParser.parse(type, cost, amount, "STONE") { }
            assertNotNull(result, input)
            checkShape(result, input)
            when (type?.trim()?.uppercase().orEmpty()) {
                "", "SELF" -> assertEquals(SkinCostType.SELF, result.type, input)
                "FREE" -> assertEquals(SkinCost.FREE, result, input)
            }
        }
    }

    @Test fun aPaidTypeWithAnUnusableAmountIsFreeNeverCharged() {
        val bad = listOf<Any?>(null, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0, 0.0, -0.0, "", "abc", "NaN", "Infinity", "-3", true)
        forEachSeed(60) { random, seed ->
            for (type in listOf("ITEM", "XP", "MONEY")) {
                val amount = bad[random.nextInt(bad.size)] ?: if (random.nextBoolean()) null else -(random.nextInt(900) + 1)
                val cost = if (type == "ITEM") "oak_log" else "level"
                assertTrue(SkinCostParser.parse(type, cost, amount, "STONE").isFree, "seed=$seed type=$type amount=$amount")
            }
        }
    }

    @Test fun theGlobalPriceIsNeverSelfAndEveryRefusalIsWarnedAbout() {
        val items = setOf("OAK_LOG", "DIAMOND")
        forEachSeed(300) { random, seed ->
            val type = pick(random, types); val cost = pick(random, costs); val amount = anyAmount(random)
            val input = "seed=$seed type=${type?.escaped()} cost=${cost?.escaped()} amount=$amount"
            assertNull(SkinCostParser.parseAllPrice(false, type, cost, amount, { true }) { }, "disabled: $input")
            val warned = ArrayList<String>()
            val price = SkinCostParser.parseAllPrice(true, type, cost, amount, { it in items }) { warned += it }
            if (price == null) assertTrue(warned.isNotEmpty(), "refused without a warning: $input")
            else {
                assertTrue(price.type != SkinCostType.SELF, "SELF as global price: $input")
                checkShape(price, input)
                if (price.type == SkinCostType.ITEM) assertTrue(SkinCostParser.materialOf(price.item) in items, "unknown item: $input")
            }
        }
    }
}
