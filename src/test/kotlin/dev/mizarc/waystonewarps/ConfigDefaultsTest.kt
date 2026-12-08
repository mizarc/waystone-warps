package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The defaults the changelog promises, read straight from the shipped config.yml. A default that drifts (a rebalance
 * switched on, a menu hidden) would change every server that never edited its config, so each one is pinned here.
 */
class ConfigDefaultsTest {
    private val lines: List<String> by lazy {
        val file = File("src/main/resources/config.yml")
        assertTrue(file.isFile, "config.yml not found; the tests must run from the project folder")
        file.readLines()
    }

    private fun scalar(text: String) = text.substringBefore(" #").trim().trim('"')

    private fun top(key: String): String {
        val line = lines.firstOrNull { it.startsWith("$key:") } ?: error("config.yml has no top-level key '$key'")
        return scalar(line.substringAfter(':'))
    }

    private fun sectionLines(name: String): List<String> =
        lines.dropWhile { it != "$name:" }.drop(1).takeWhile { it.isBlank() || it.startsWith(" ") || it.startsWith("#") }

    private fun nested(section: String, key: String): String {
        val line = sectionLines(section).firstOrNull { it.startsWith("  $key:") }
            ?: error("config.yml has no '$key' under '$section'")
        return scalar(line.substringAfter(':'))
    }

    private fun listUnder(section: String, key: String): List<String> =
        sectionLines(section).dropWhile { !it.startsWith("  $key:") }.drop(1)
            .takeWhile { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }

    // 1.5.0 rebalances ship switched off

    @Test
    fun theRebalancesAreOffByDefault() {
        assertEquals("0", top("maximum_warp_limit"), "0 keeps the original hard limit")
        assertEquals("false", top("teleport_cost_dimension_scaling"))
    }

    @Test
    fun theDimensionMultipliersMatchTheChangelog() {
        assertEquals(8.0, top("teleport_cost_nether_multiplier").toDouble())
        assertEquals(16.0, top("teleport_cost_end_multiplier").toDouble())
    }

    @Test
    fun warpGroupsAndTheWarpMenuViaTheWaystoneAreOnByDefault() {
        assertEquals("true", top("warp_groups_enabled"))
        assertEquals("true", top("warps_menu_via_waystone"))
    }

    @Test
    fun theMoveRadiusIs500BlocksByDefault() {
        assertEquals(500.0, top("warp_move_radius").toDouble())
    }

    @Test
    fun theDefaultSkinPackIsEnabledAndAFallbackSkinIsNamed() {
        assertEquals(listOf("default"), listUnder("skin_packs", "skin_packs").ifEmpty {
            lines.dropWhile { it != "skin_packs:" }.drop(1).takeWhile { it.trim().startsWith("- ") }
                .map { it.trim().removePrefix("- ").trim() }
        })
        assertTrue(top("default_waystone_skin").isNotBlank(), "the fallback skin must not be blank")
    }

    // Integrations (config version 20: everything that talks to another plugin lives under `integrations:`)

    /** The lines under the key `header` that sits at [indent] spaces (comments and blank lines inside included). */
    private fun indented(header: String, indent: Int): List<String> {
        val pad = " ".repeat(indent)
        val found = lines.dropWhile { it != "$pad$header:" }
        assertTrue(found.isNotEmpty(), "config.yml has no '$header' at indent $indent")
        return found.drop(1).takeWhile { it.isBlank() || it.startsWith("$pad ") }
    }

    private fun mapValue(map: String, key: String): String {
        val line = indented(map, 4).firstOrNull { it.startsWith("      $key:") } ?: error("config.yml has no '$key' under integrations.maps.$map")
        return scalar(line.substringAfter(':'))
    }

    private fun mapList(map: String, key: String): List<String> =
        indented(map, 4).dropWhile { !it.startsWith("      $key:") }.drop(1)
            .takeWhile { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }

    private fun integrationValue(name: String, key: String): String {
        val line = indented(name, 2).firstOrNull { it.startsWith("    $key:") } ?: error("config.yml has no '$key' under integrations.$name")
        return scalar(line.substringAfter(':'))
    }

    @Test
    fun everyMapIsOnAndShowsOnlyPublicAndGlobal() {
        for (map in listOf("bluemap", "dynmap", "squaremap", "pl3xmap")) {
            assertEquals("true", mapValue(map, "enabled"), map)
            assertEquals(listOf("PUBLIC", "GLOBAL"), mapList(map, "show_access_levels"), "private waystones must stay hidden on $map")
        }
    }

    @Test
    fun everyMapSectionHasTheSharedKeys() {
        for (map in listOf("bluemap", "dynmap", "squaremap", "pl3xmap")) {
            for (key in dev.mizarc.waystonewarps.infrastructure.integrations.maps.MapSettings.COMMON_KEYS) {
                assertTrue(indented(map, 4).any { it.startsWith("      $key:") }, "$map has no $key")
            }
        }
    }

    @Test
    fun blueMapHidesWhenFarOut() {
        assertEquals(16000, mapValue("bluemap", "hide_when_zoomed_out_blocks").toInt())
    }

    @Test
    fun dynmapUsesTheDiamondAtEveryZoom() {
        assertEquals("diamond", mapValue("dynmap", "icon"))
        assertEquals(-1, mapValue("dynmap", "min_zoom").toInt())
        assertEquals("false", mapValue("dynmap", "hide_by_default"))
    }

    @Test
    fun squaremapAndPl3xmapUseTheBuiltInIcon() {
        for (map in listOf("squaremap", "pl3xmap")) {
            assertEquals("", mapValue(map, "icon"), "an empty icon is the built-in diamond on $map")
            assertEquals(20, mapValue(map, "icon_size").toInt())
            assertEquals("false", mapValue(map, "hide_by_default"))
        }
    }

    @Test
    fun theOtherIntegrationsAreOnByDefault() {
        assertEquals("true", integrationValue("bedrock", "forms_enabled"))
        for (name in listOf("vault", "towny", "multiverse_inventories", "worldguard", "placeholderapi", "plan")) assertEquals("true", integrationValue(name, "enabled"), name)
        assertEquals("true", integrationValue("placeholderapi", "parse_messages"))
    }

    @Test
    fun theOldTopLevelIntegrationSectionsAreGone() {
        for (old in listOf("bluemap", "dynmap", "squaremap", "pl3xmap", "bedrock")) {
            assertTrue(lines.none { it == "$old:" }, "$old: should live under integrations: now")
        }
        assertEquals(25, top("config_version").toInt())
    }

    // 1.6.0 menu click limit

    @Test
    fun theMenuClickLimitIsThreeSecondsByDefault() {
        assertEquals(3, top("menu_action_cooldown").toInt())
    }

    @Test
    fun walkingDiscoveryAndPetsAreOnByDefault() {
        assertEquals(4, top("discovery_proximity_radius").toInt())
        assertEquals("true", top("teleport_pets"))
        assertEquals(8, top("teleport_pets_radius").toInt())
        assertEquals(5, top("teleport_pets_max").toInt())
    }

    @Test
    fun leashedMobsAndMountsFollowOnceTeleportPetsIsOn() {
        assertEquals("true", top("teleport_pets"))
        assertEquals("true", top("teleport_leashed"))
        assertEquals("true", top("teleport_mounts"))
    }

    @Test
    fun usageStatisticsAreOnAndSavedEveryFiveMinutes() {
        assertEquals("true", top("usage_stats"))
        assertEquals(300, top("usage_flush_seconds").toInt())
    }

    @Test
    fun newCoOwnersStartWithEveryPermissionAndMetricsAreOn() {
        assertEquals(
            listOf("ACCESS", "PLAYERS", "RENAME", "ICON", "SKIN", "GROUP", "MOVE"),
            lines.dropWhile { !it.startsWith("coowner_default_permissions:") }.drop(1)
                .takeWhile { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }
        )
        assertEquals("true", nested("metrics", "enabled"))
    }

    @Test
    fun skinsCostWhatTheirPacksSayByDefault() {
        assertEquals("false", nested("skins_global_price", "enabled"))
        assertEquals("ITEM", nested("skins_global_price", "cost_type"))
        assertEquals("DIAMOND", nested("skins_global_price", "cost"))
        assertEquals("1", nested("skins_global_price", "amount"))
    }

    @Test
    fun thePlatformBlocksLiveInTheOverridesFolder() {
        assertEquals("overrides/platform_replace_blocks.yml", top("platform_replace_blocks"))
        val file = File("src/main/resources/overrides/platform_replace_blocks.yml")
        assertTrue(file.isFile, "the bundled overrides/platform_replace_blocks.yml is missing")
        val blocks = file.readLines().dropWhile { it != "blocks:" }.drop(1)
            .filter { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }
        assertTrue(blocks.size > 100, "only ${blocks.size} blocks in the bundled list")
        for (name in listOf("AIR", "WATER", "LAVA", "COBWEB", "OAK_TRAPDOOR")) assertTrue(name in blocks, "$name is missing")
        assertEquals(blocks.size, blocks.toSet().size, "a block is listed twice")
    }

    @Test
    fun ownersMayTransferTheirWaystones() {
        assertEquals("true", top("owner_transfer"))
    }

    @Test
    fun theAuditLogIsOnWithNinetyDaysAndFiveThousandEntries() {
        assertEquals("true", top("audit_log_enabled"))
        assertEquals("90", top("audit_log_retention_days"))
        assertEquals("5000", top("audit_log_max_entries"))
    }

    @Test
    fun deletedWaystonesAreKeptForSixMonthsByDefault() {
        assertEquals("180", top("soft_delete_days"))
    }

    // 1.9.0 default review (new config files only; existing servers keep their values)

    @Test
    fun theSafeQualityOfLifeOptionsAreOnByDefault() {
        assertEquals("true", top("teleport_cancel_on_damage"))
        assertEquals("true", top("boss_bar_enabled"))
    }

    @Test
    fun theUpdateCheckerDownloadsNewVersionsByDefault() {
        assertEquals("true", nested("update", "enabled"))
        assertEquals("true", nested("update", "download"))
        assertEquals("true", nested("update", "rename_jar"))
    }

    @Test
    fun theStartupBackupIsSkippedWhenTheNewestIsLessThanSixHoursOld() {
        assertEquals("6", nested("database", "backup_min_hours"))
    }

    @Test
    fun noWorldIsDisabledByDefault() {
        assertEquals("[]", top("disabled_worlds"))
    }

    @Test
    fun theTrashReminderIsOnByDefault() {
        assertEquals("true", top("trash_startup_notice"))
    }

    @Test
    fun theInactiveOwnerCleanupIsOffAndOnlyFlagsByDefault() {
        assertEquals("0", top("inactive_owner_days"))
        assertEquals("FLAG", top("inactive_owner_action"))
    }

    @Test
    fun theInactiveCleanupHasNoRemovalCapAndNoExemptionsByDefault() {
        assertEquals("0", top("inactive_owner_max_removals"))
        assertEquals("[]", top("inactive_owner_exempt"))
    }
}
