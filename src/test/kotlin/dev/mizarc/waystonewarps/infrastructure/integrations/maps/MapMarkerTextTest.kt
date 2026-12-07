package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The text the web map integrations show: names without colour codes, and popups nobody can inject markup into. */
class MapMarkerTextTest {
    @Test
    fun colourCodesAreStrippedFromNames() {
        assertEquals("Spawn", MapMarkerText.plainName("§6Spawn"))
        assertEquals("Red Gate", MapMarkerText.plainName("§x§f§f§0§0§0§0Red §lGate"))
        assertEquals("Plain", MapMarkerText.plainName("Plain"))
    }

    @Test
    fun aNameMadeOnlyOfCodesKeepsItsOriginalText() {
        assertEquals("§6", MapMarkerText.plainName("§6"), "an empty label would be worse than an odd one")
        assertEquals("§6§l", MapMarkerText.plainName("§6§l"))
    }

    @Test
    fun surroundingSpacesAreTrimmed() {
        assertEquals("Home", MapMarkerText.plainName("  §aHome  "))
    }

    @Test
    fun htmlSpecialCharactersAreEscaped() {
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", MapMarkerText.escapeHtml("<b>&\"'"))
        assertEquals("nothing special", MapMarkerText.escapeHtml("nothing special"))
    }

    @Test
    fun theAmpersandIsEscapedFirstSoEntitiesAreNotDoubled() {
        assertEquals("&amp;lt;", MapMarkerText.escapeHtml("&lt;"))
    }

    @Test
    fun theWaystoneNameIsEscapedInThePopup() {
        val html = MapMarkerText.popupHtml("<script>alert(1)</script>", "Alex", 1, 2, 3)
        assertFalse("<script>" in html, "a name must never become markup")
        assertTrue("&lt;script&gt;alert(1)&lt;/script&gt;" in html)
    }

    @Test
    fun theOwnerNameIsEscapedAndLeftOutWhenNull() {
        val withOwner = MapMarkerText.popupHtml("Spawn", "A<b>", 0, 0, 0)
        assertTrue("by A&lt;b&gt;" in withOwner)
        assertFalse("A<b>" in withOwner)

        val withoutOwner = MapMarkerText.popupHtml("Spawn", null, 0, 0, 0)
        assertFalse("by " in withoutOwner, "no owner line when the owner is hidden or unknown")
    }

    @Test
    fun theFirstLegacyColourOfANameIsFound() {
        assertEquals(0xFFAA00, MapMarkerText.firstColour("§6Spawn"))
        assertEquals(0x55FF55, MapMarkerText.firstColour("Home §Atwo §cred"), "codes are case-insensitive, the first one wins")
        assertEquals(0x5555FF, MapMarkerText.firstColour("§lBold §9blue"), "formatting codes are skipped")
    }

    @Test
    fun aHexColourIsReadFromTheSectionSignForm() {
        assertEquals(0xFF8800, MapMarkerText.firstColour("§x§f§f§8§8§0§0Orange"))
    }

    @Test
    fun aNameWithoutAColourHasNone() {
        assertEquals(null, MapMarkerText.firstColour("Plain"))
        assertEquals(null, MapMarkerText.firstColour("§lJust bold"))
        assertEquals(null, MapMarkerText.firstColour(""))
        assertEquals(null, MapMarkerText.firstColour("ends with §"))
    }

    @Test
    fun darkIconsGetAWhiteOutlineAndLightOnesADarkOne() {
        assertEquals(0xFFFFFF, MapMarkerText.outlineColour(0x000000))
        assertEquals(0xFFFFFF, MapMarkerText.outlineColour(0x0000AA))
        assertEquals(0x10243A, MapMarkerText.outlineColour(0x8FD3FF))
        assertEquals(0x10243A, MapMarkerText.outlineColour(0xFFFFFF))
    }

    @Test
    fun theCoordinatesAreInThePopup() {
        val html = MapMarkerText.popupHtml("Spawn", null, -25000, 380, 12)
        assertTrue("X: -25000  Y: 380  Z: 12" in html)
    }

    @Test
    fun aMapWorldIsFoundByTheWorldNameFirstAndThenByItsKey() {
        val names = listOf("world", "minecraft:overworld", "minecraft:the_nether")
        assertEquals("world", MapMarkerText.matchWorldName(names, "world", "minecraft:overworld"))
        assertEquals("minecraft:the_nether", MapMarkerText.matchWorldName(names, "world_nether", "minecraft:the_nether"))
    }

    @Test
    fun theMatchIgnoresCaseAndAnUnusedNamespace() {
        assertEquals("Survival", MapMarkerText.matchWorldName(listOf("Survival"), "survival", "minecraft:survival"))
        assertEquals("the_end", MapMarkerText.matchWorldName(listOf("the_end"), "world_the_end", "minecraft:the_end"))
    }

    @Test
    fun aWorldTheMapDoesNotListHasNoMatch() {
        assertEquals(null, MapMarkerText.matchWorldName(listOf("world"), "creative", "minecraft:creative"))
        assertEquals(null, MapMarkerText.matchWorldName(emptyList(), "world", "minecraft:overworld"))
    }
}
