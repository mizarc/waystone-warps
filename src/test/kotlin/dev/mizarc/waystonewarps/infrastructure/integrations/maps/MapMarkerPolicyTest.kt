package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The one rule for which waystones get a map marker: private ones must never leak onto a map. */
class MapMarkerPolicyTest {
    private fun settings(levels: Set<WarpAccess>) = MapSettings(
        markerSetLabel = "Waystones", showOwner = true, visibleAccessLevels = levels,
        iconSetting = "", iconSize = 20, hideByDefault = false
    )

    private fun warp(access: WarpAccess) = Warp(
        UUID.randomUUID(), UUID.randomUUID(), Instant.now(), "w", UUID.randomUUID(), Position3D(0, 64, 0),
        "LODESTONE", IconMeta(), "STONE", access, null
    )

    @Test
    fun onlyTheListedLevelsShow() {
        val publicAndGlobal = settings(setOf(WarpAccess.PUBLIC, WarpAccess.GLOBAL))
        assertTrue(MapMarkerPolicy.shouldShow(WarpAccess.PUBLIC, publicAndGlobal))
        assertTrue(MapMarkerPolicy.shouldShow(WarpAccess.GLOBAL, publicAndGlobal))
        assertFalse(MapMarkerPolicy.shouldShow(WarpAccess.PRIVATE, publicAndGlobal), "private stays off the map")
    }

    @Test
    fun noLevelsListedMeansNothingShows() {
        val none = settings(emptySet())
        for (level in WarpAccess.entries) assertFalse(MapMarkerPolicy.shouldShow(level, none))
    }

    @Test
    fun theWarpOverloadUsesTheWarpsAccessLevel() {
        val onlyPrivate = settings(setOf(WarpAccess.PRIVATE))
        assertTrue(MapMarkerPolicy.shouldShow(warp(WarpAccess.PRIVATE), onlyPrivate))
        assertFalse(MapMarkerPolicy.shouldShow(warp(WarpAccess.PUBLIC), onlyPrivate))
        assertEquals(MapMarkerPolicy.shouldShow(WarpAccess.GLOBAL, onlyPrivate), MapMarkerPolicy.shouldShow(warp(WarpAccess.GLOBAL), onlyPrivate))
    }
}
