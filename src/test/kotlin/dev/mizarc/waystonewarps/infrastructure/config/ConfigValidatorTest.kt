package dev.mizarc.waystonewarps.infrastructure.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The startup check of config.yml values. It only reports, so these tests look at the messages. */
class ConfigValidatorTest {
    private fun run(
        values: Map<String, Any?> = emptyMap(),
        sections: Map<String, Set<String>> = emptyMap(),
        materials: Set<String> = setOf("DIAMOND", "ENDER_PEARL"),
        worlds: Set<String>? = setOf("world", "world_nether"),
        skins: Set<String>? = setOf("SMOOTH_STONE"),
        groups: Set<String>? = setOf("Hubs")
    ) = ConfigValidator.validate(ConfigValidator.Input(
        get = { values[it] },
        childKeys = { sections[it] ?: emptySet() },
        materialExists = { it.uppercase() in materials },
        worldNames = worlds, skinKeys = skins, groupNames = groups
    ))

    @Test
    fun aCleanConfigHasNoProblems() {
        assertTrue(run(mapOf(
            "extra_warp_cost_item" to "diamond", "teleport_cost_item" to "ENDER_PEARL", "extra_warp_cost_type" to "xp",
            "database.type" to "SQLITE", "discovery_proximity_radius" to 4, "soft_delete_days" to 180,
            "default_group" to "hubs", "default_waystone_skin" to "SMOOTH_STONE", "disabled_worlds" to listOf("WORLD_NETHER")
        )).isEmpty())
    }

    @Test
    fun unknownMaterialsAreNamedTogetherInOneLine() {
        val problems = run(mapOf("extra_warp_cost_item" to "DIAMON", "teleport_cost_item" to "ENDER_PEARLL"))
        assertEquals(1, problems.size)
        assertTrue("extra_warp_cost_item 'DIAMON'" in problems[0] && "teleport_cost_item 'ENDER_PEARLL'" in problems[0])
    }

    @Test
    fun enumTyposSayWhatIsUsedInstead() {
        val problems = run(mapOf(
            "extra_warp_cost_type" to "MONY", "extra_warp_cost_scale_mode" to "LINEAR",
            "inactive_owner_action" to "DELETE", "database.type" to "POSTGRES"
        ))
        assertEquals(4, problems.size)
        assertTrue(problems.any { "extra_warp_cost_type 'MONY'" in it && "ITEM is used" in it })
        assertTrue(problems.any { "database.type" in it && "SQLITE is used" in it })
    }

    @Test
    fun aWorldCostTypeTypoIsFound() {
        val problems = run(mapOf("teleport_cost_worlds.world_nether.type" to "GOLD"),
            sections = mapOf("teleport_cost_worlds" to setOf("world_nether")))
        assertEquals(1, problems.size)
        assertTrue("teleport_cost_worlds.world_nether.type" in problems[0])
    }

    @Test
    fun theUsageSaveIntervalIsCheckedAgainstItsRange() {
        val problems = run(mapOf("usage_flush_seconds" to 5))
        assertEquals(1, problems.size)
        assertTrue("usage_flush_seconds 5" in problems[0] && "30 is used" in problems[0], problems[0])
        assertTrue(run(mapOf("usage_flush_seconds" to 300)).isEmpty())
        assertTrue(run(mapOf("usage_flush_seconds" to 5000)).single().contains("3600 is used"))
    }

    @Test
    fun theBackupAgeIsCheckedAgainstItsRange() {
        assertTrue(run(mapOf("database.backup_min_hours" to 6)).isEmpty())
        assertTrue(run(mapOf("database.backup_min_hours" to 0)).isEmpty())
        assertTrue(run(mapOf("database.backup_min_hours" to 500)).single().contains("168 is used"))
        assertTrue(run(mapOf("database.backup_min_hours" to -2)).single().contains("0 is used"))
    }

    @Test
    fun outOfRangeNumbersSayWhichValueIsUsed() {
        val problems = run(mapOf(
            "discovery_proximity_radius" to 100, "soft_delete_days" to -5, "menu_action_cooldown" to -1,
            "teleport_pets_radius" to 0.5, "audit_log_max_entries" to "lots"
        ))
        assertEquals(5, problems.size)
        assertTrue(problems.any { "discovery_proximity_radius 100" in it && "64 is used" in it })
        assertTrue(problems.any { "soft_delete_days -5" in it && "-1 is used" in it })
        assertTrue(problems.any { "menu_action_cooldown -1" in it && "0 is used" in it })
        assertTrue(problems.any { "teleport_pets_radius 0.5" in it && "1 is used" in it })
        assertTrue(problems.any { "'lots' is not a number" in it })
    }

    @Test
    fun valuesInsideTheirRangeAreQuiet() {
        assertTrue(run(mapOf("discovery_proximity_radius" to 64, "soft_delete_days" to -1, "teleport_pets_radius" to 32.0)).isEmpty())
    }

    @Test
    fun badAccessLevelsOfTheMapsAreListed() {
        val problems = run(mapOf(
            "integrations.maps.bluemap.show_access_levels" to listOf("PUBLIC", "SECRET"),
            "integrations.maps.dynmap.show_access_levels" to listOf("global")
        ))
        assertEquals(1, problems.size)
        assertTrue("bluemap: 'SECRET'" in problems[0])
    }

    @Test
    fun theMapIconSizeAndZoomAreCheckedAtTheirNewPaths() {
        val problems = run(mapOf(
            "integrations.maps.bluemap.icon_size" to 2, "integrations.maps.pl3xmap.icon_size" to 200,
            "integrations.maps.dynmap.min_zoom" to 30, "integrations.maps.squaremap.icon_size" to 20
        ))
        assertEquals(3, problems.size)
        assertTrue(problems.any { "integrations.maps.bluemap.icon_size" in it && "8" in it })
    }

    @Test
    fun theOldTopLevelMapKeysAreNoLongerRead() {
        assertTrue(run(mapOf("bluemap.show_access_levels" to listOf("SECRET"), "bluemap.icon_size" to 1)).isEmpty())
    }

    @Test
    fun aMissingGroupOrSkinIsReportedButNotWhenUnknown() {
        val values = mapOf("default_group" to "Nope", "default_waystone_skin" to "GOLD_BLOCK")
        assertEquals(2, run(values).size)
        assertTrue(run(values, skins = null, groups = null).isEmpty(), "nothing to compare with")
        assertTrue(run(values, skins = emptySet(), groups = null).isEmpty(), "no skins loaded at all is a different problem")
    }

    @Test
    fun unknownWorldsAreNamedAndOnlyWhenTheWorldsAreKnown() {
        val values = mapOf("disabled_worlds" to listOf("world", "Mars"))
        val sections = mapOf("teleport_cost_worlds" to setOf("world_nether", "Venus"))
        val problems = run(values, sections)
        assertEquals(2, problems.size)
        assertTrue(problems.any { "disabled_worlds" in it && "Mars" in it && "world," !in it })
        assertTrue(problems.any { "teleport_cost_worlds" in it && "Venus" in it })
        assertTrue(run(values, sections, worlds = null).isEmpty())
    }

    @Test
    fun coOwnerStartingPermissionsAreCheckedByName() {
        assertTrue(run(mapOf("coowner_default_permissions" to listOf("rename", "ICON"))).isEmpty())
        assertTrue(run(mapOf("coowner_default_permissions" to emptyList<String>())).isEmpty())
        val unknown = run(mapOf("coowner_default_permissions" to listOf("RENAME", "FLY")))
        assertEquals(1, unknown.size)
        assertTrue("FLY" in unknown[0] && "MOVE" in unknown[0])
        val notAList = run(mapOf("coowner_default_permissions" to "RENAME"))
        assertEquals(1, notAList.size)
        assertTrue("list" in notAList[0])
    }

    @Test
    fun theSkinPriceIsOnlyCheckedWhenItIsOn() {
        assertTrue(run(mapOf("skins_global_price.enabled" to false, "skins_global_price.cost_type" to "NOPE")).isEmpty())
        assertTrue(run(mapOf(
            "skins_global_price.enabled" to true, "skins_global_price.cost_type" to "ITEM",
            "skins_global_price.cost" to "DIAMOND", "skins_global_price.amount" to 2
        )).isEmpty())
        assertTrue(run(mapOf("skins_global_price.enabled" to true, "skins_global_price.cost_type" to "FREE")).isEmpty())
    }

    @Test
    fun aBadSkinPriceSaysThePackPricesStay() {
        val badType = run(mapOf("skins_global_price.enabled" to true, "skins_global_price.cost_type" to "GOLD"))
        assertEquals(1, badType.size)
        assertTrue("cost_type 'GOLD'" in badType[0] && "own prices are used" in badType[0])
        val noAmount = run(mapOf(
            "skins_global_price.enabled" to true, "skins_global_price.cost_type" to "ITEM", "skins_global_price.cost" to "DIAMOND",
            "skins_global_price.amount" to 0
        ))
        assertEquals(1, noAmount.size)
        val badItem = run(mapOf(
            "skins_global_price.enabled" to true, "skins_global_price.cost_type" to "ITEM", "skins_global_price.cost" to "DIAMON",
            "skins_global_price.amount" to 1
        ))
        assertEquals(1, badItem.size)
        assertTrue("minecraft:diamon" in badItem[0])
    }
}
