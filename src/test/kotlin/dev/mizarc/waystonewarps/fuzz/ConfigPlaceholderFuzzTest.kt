package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.application.TestWaystoneStats
import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import dev.mizarc.waystonewarps.infrastructure.config.ConfigValidator
import java.util.Random
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Seeded random config values and placeholder names: the validator never throws, placeholders keep their rules. */
class ConfigPlaceholderFuzzTest {
    private val keys = listOf(
        "extra_warp_cost_item", "teleport_cost_item", "extra_warp_cost_type", "teleport_cost_type", "extra_warp_cost_scale_mode",
        "inactive_owner_action", "database.type", "skins_global_price.enabled", "skins_global_price.cost_type", "skins_global_price.cost",
        "skins_global_price.amount", "coowner_default_permissions", "extra_warp_cost_start", "extra_warp_cost_increase", "extra_warp_cost_scale_every",
        "teleport_pets_radius", "teleport_pets_max", "discovery_proximity_radius", "menu_action_cooldown", "audit_log_retention_days",
        "audit_log_max_entries", "soft_delete_days", "usage_flush_seconds", "database.backup_min_hours", "inactive_owner_days",
        "inactive_owner_max_removals", "integrations.maps.bluemap.icon_size", "integrations.maps.squaremap.icon_size",
        "integrations.maps.pl3xmap.icon_size", "integrations.maps.dynmap.min_zoom", "integrations.maps.dynmap.show_access_levels",
        "integrations.maps.bluemap.show_access_levels", "default_group", "default_waystone_skin", "disabled_worlds",
        "teleport_cost_worlds.nether.type", "teleport_cost_worlds.End.type"
    )

    private fun value(r: Random, depth: Int = 0): Any? = when (r.nextInt(if (depth > 1) 7 else 9)) {
        0 -> null
        1 -> r.nextInt(200) - 50
        2 -> r.nextLong()
        3 -> listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.0, 1e300, r.nextDouble() * 100)[r.nextInt(6)]
        4 -> listOf("true", "ITEM", "xp", "MONEY", "level", "ADDITIVE", "REMOVE", "mysql", "nether", "PUBLIC", "all", "DIAMOND")[r.nextInt(12)]
        5 -> randomText(r, HOSTILE, 12)
        6 -> r.nextBoolean()
        7 -> List(r.nextInt(5)) { value(r, depth + 1) }
        else -> mapOf("a" to value(r, depth + 1))
    }

    private fun input(r: Random, values: Map<String, Any?>): ConfigValidator.Input {
        val names = listOf("world", "nether", "End", "x")
        val set = { names.filter { r.nextBoolean() }.toSet() }
        val known = setOf("DIAMOND", "OAK_LOG")
        return ConfigValidator.Input(
            get = { values[it] }, childKeys = { if (it == "teleport_cost_worlds") set() else emptySet() },
            materialExists = { it.uppercase() in known }, worldNames = if (r.nextInt(3) == 0) null else set(),
            skinKeys = if (r.nextInt(3) == 0) null else set(), groupNames = if (r.nextInt(3) == 0) null else set()
        )
    }

    @Test fun anyConfigValuesGiveProblemLinesAndNeverThrow() {
        forEachSeed(400) { random, seed ->
            val values = keys.filter { random.nextInt(10) < 6 }.associateWith { value(random) }
            val a = ConfigValidator.validate(input(Random(seed + values.size), values))
            assertTrue(a.all { it.isNotBlank() }, "bad problem line: seed=$seed values=${values.toString().escaped()} -> $a")
            assertEquals(a, ConfigValidator.validate(input(Random(seed + values.size), values)), "not deterministic: seed=$seed")
        }
        assertEquals(emptyList<String>(), ConfigValidator.validate(ConfigValidator.Input({ null }, { emptySet() }, { true }, null, null, null)))
    }

    private val playerParams = listOf("owned", "limit", "owned_remaining", "discovered", "teleports", "most_used")
    private val known = playerParams + listOf("total", "total_teleports")

    private fun stats(r: Random, id: UUID) = TestWaystoneStats().also {
        it.owned[id] = r.nextInt(1000); it.limits[id] = listOf(-1, 0, 5, Int.MAX_VALUE, r.nextInt(500), Int.MIN_VALUE)[r.nextInt(6)]
        it.discovered[id] = r.nextInt(1000); it.teleports[id] = r.nextLong(); if (r.nextBoolean()) it.mostUsed[id] = randomText(r, HOSTILE, 10)
        it.warps = r.nextInt(); it.totalTeleportCount = r.nextLong()
    }

    @Test fun placeholdersTrimAndIgnoreCaseUnknownIsNullAndNoPlayerIsEmpty() {
        forEachSeed(200) { random, seed ->
            val id = UUID(random.nextLong(), random.nextLong()); val s = stats(random, id); val p = WaystonePlaceholders(s)
            for (name in known) {
                val messy = " \t" + name.map { if (random.nextBoolean()) it.uppercaseChar() else it }.joinToString("") + "\n "
                assertEquals(p.resolve(id, name), p.resolve(id, messy), "seed=$seed name=$name")
                assertNotNull(p.resolve(id, name), "seed=$seed name=$name")
                if (name in playerParams) assertEquals("", p.resolve(null, messy), "no player: seed=$seed name=$name")
            }
            assertEquals(s.warps.toString(), p.resolve(null, "total"), "seed=$seed")
            assertEquals(s.totalTeleportCount.toString(), p.resolve(id, "total_teleports"), "seed=$seed")
            val unlimited = { n: Int -> if (n < 0 || n == Int.MAX_VALUE) "unlimited" else n.toString() }
            assertEquals(unlimited(s.limitFor(id)), p.resolve(id, "limit"), "limit seed=$seed")
            assertEquals(unlimited(s.remainingFor(id)), p.resolve(id, "owned_remaining"), "remaining seed=$seed")
            val junk = randomText(random, "abc_ %\n\u00e4", 12)
            if (junk.trim().lowercase() !in known) assertNull(p.resolve(id, junk), why(seed, junk))
        }
    }
}
