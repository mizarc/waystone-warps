package dev.mizarc.waystonewarps.infrastructure.services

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
    fun theCoordinatesAreInThePopup() {
        val html = MapMarkerText.popupHtml("Spawn", null, -25000, 380, 12)
        assertTrue("X: -25000  Y: 380  Z: 12" in html)
    }
}
