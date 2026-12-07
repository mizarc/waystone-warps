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

    // 1.1.3 BlueMap

    @Test
    fun blueMapIsOnShowsOnlyPublicAndGlobalAndHidesWhenFarOut() {
        assertEquals("true", nested("bluemap", "enabled"))
        assertEquals(listOf("PUBLIC", "GLOBAL"), listUnder("bluemap", "show_access_levels"), "private waystones must stay hidden")
        assertEquals(16000, nested("bluemap", "hide_when_zoomed_out_blocks").toInt())
    }

    // 1.8.0 Dynmap

    @Test
    fun dynmapIsOnShowsOnlyPublicAndGlobalAndShowsAtEveryZoom() {
        assertEquals("true", nested("dynmap", "enabled"))
        assertEquals(listOf("PUBLIC", "GLOBAL"), listUnder("dynmap", "show_access_levels"), "private waystones must stay hidden")
        assertEquals("diamond", nested("dynmap", "icon"))
        assertEquals(-1, nested("dynmap", "min_zoom").toInt())
        assertEquals("false", nested("dynmap", "hide_by_default"))
    }

    @Test
    fun squaremapIsOnShowsOnlyPublicAndGlobalWithTheBuiltInIcon() {
        assertEquals("true", nested("squaremap", "enabled"))
        assertEquals(listOf("PUBLIC", "GLOBAL"), listUnder("squaremap", "show_access_levels"), "private waystones must stay hidden")
        assertEquals("", nested("squaremap", "icon"), "an empty icon is the built-in diamond")
        assertEquals(20, nested("squaremap", "icon_size").toInt())
        assertEquals("false", nested("squaremap", "hide_by_default"))
    }

    @Test
    fun pl3xmapIsOnShowsOnlyPublicAndGlobalWithTheBuiltInIcon() {
        assertEquals("true", nested("pl3xmap", "enabled"))
        assertEquals(listOf("PUBLIC", "GLOBAL"), listUnder("pl3xmap", "show_access_levels"), "private waystones must stay hidden")
        assertEquals("", nested("pl3xmap", "icon"), "an empty icon is the built-in diamond")
        assertEquals(20, nested("pl3xmap", "icon_size").toInt())
        assertEquals("false", nested("pl3xmap", "hide_by_default"))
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
    fun theUpdateCheckerOnlyTellsAdminsByDefault() {
        assertEquals("true", nested("update", "enabled"))
        assertEquals("false", nested("update", "download"))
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
