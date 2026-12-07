package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.integrations.ValueSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The options every web map shares: what an empty section means, how numbers are limited, how bad names are treated. */
class MapSettingsTest {
    private class Values(private val values: Map<String, Any?> = emptyMap()) : ValueSource {
        override fun getString(key: String) = values[key] as? String
        override fun getInt(key: String, default: Int) = (values[key] as? Int) ?: default
        override fun getBoolean(key: String, default: Boolean) = (values[key] as? Boolean) ?: default
        @Suppress("UNCHECKED_CAST")
        override fun getStringList(key: String) = (values[key] as? List<String>) ?: emptyList()
    }

    @Test
    fun anEmptySectionGivesTheCodeDefaults() {
        val settings = MapSettings.read(Values())
        assertEquals("Waystones", settings.markerSetLabel)
        assertTrue(settings.showOwner)
        assertEquals("", settings.iconSetting)
        assertEquals(20, settings.iconSize)
        assertFalse(settings.hideByDefault)
        assertTrue(settings.visibleAccessLevels.isEmpty(), "no levels listed means nothing is shown, as before")
    }

    @Test
    fun valuesAreReadAsGiven() {
        val settings = MapSettings.read(Values(mapOf(
            "marker_set_label" to "Hubs", "show_owner" to false, "icon" to "  pin.png ", "icon_size" to 32,
            "hide_by_default" to true, "show_access_levels" to listOf("PUBLIC")
        )))
        assertEquals("Hubs", settings.markerSetLabel)
        assertFalse(settings.showOwner)
        assertEquals("pin.png", settings.iconSetting, "the icon option is trimmed")
        assertEquals(32, settings.iconSize)
        assertTrue(settings.hideByDefault)
        assertEquals(setOf(WarpAccess.PUBLIC), settings.visibleAccessLevels)
    }

    @Test
    fun theIconSizeIsKeptBetweenTheLimits() {
        assertEquals(8, MapSettings.read(Values(mapOf("icon_size" to 1))).iconSize)
        assertEquals(64, MapSettings.read(Values(mapOf("icon_size" to 500))).iconSize)
        assertEquals(8, MapSettings.read(Values(mapOf("icon_size" to -5))).iconSize)
    }

    @Test
    fun accessLevelNamesIgnoreCaseAndSpacesAndBadOnesAreDropped() {
        assertEquals(
            setOf(WarpAccess.PUBLIC, WarpAccess.GLOBAL),
            MapSettings.parseAccessLevels(listOf("public", " Global ", "SECRET", ""))
        )
        assertTrue(MapSettings.parseAccessLevels(emptyList()).isEmpty())
    }

    @Test
    fun theCommonKeysAreTheOnesEveryMapSectionMustHave() {
        assertEquals(listOf("enabled", "marker_set_label", "show_access_levels", "show_owner", "icon"), MapSettings.COMMON_KEYS)
    }
}
