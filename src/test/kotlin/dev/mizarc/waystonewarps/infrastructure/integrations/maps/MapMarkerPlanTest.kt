package dev.mizarc.waystonewarps.infrastructure.integrations.maps

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** What each waystone event does to a web map's markers: add, replace, remove or nothing, for the shown access levels. */
class MapMarkerPlanTest {
    private val world = UUID.randomUUID()
    private val settings = MapSettings("Waystones", true, setOf(WarpAccess.PUBLIC, WarpAccess.GLOBAL), "", 20, false)

    private fun warp(access: WarpAccess, worldId: UUID = world) = Warp(
        UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH, "w", worldId, Position3D(0, 64, 0),
        "LODESTONE", IconMeta(), "STONE", access, null
    )

    @Test
    fun aNewPublicWaystoneIsAddedAndNothingIsRemoved() {
        val w = warp(WarpAccess.PUBLIC)
        val change = MapMarkerPlan.created(w, settings)
        assertNull(change.remove)
        assertSame(w, change.add)
    }

    @Test
    fun aNewGlobalWaystoneIsAdded() {
        val w = warp(WarpAccess.GLOBAL)
        assertSame(w, MapMarkerPlan.created(w, settings).add)
    }

    @Test
    fun aNewPrivateWaystoneCausesNoChangeAtAll() {
        val change = MapMarkerPlan.created(warp(WarpAccess.PRIVATE), settings)
        assertNull(change.remove)
        assertNull(change.add)
    }

    @Test
    fun anUpdatedShownWaystoneIsRemovedThenAddedSoARenameOrMoveReplacesTheMarker() {
        val w = warp(WarpAccess.PUBLIC)
        val change = MapMarkerPlan.updated(w, settings)
        assertEquals(w.id, change.remove)
        assertSame(w, change.add)
    }

    @Test
    fun lockingAShownWaystoneRemovesItsMarkerAndAddsNone() {
        val w = warp(WarpAccess.PUBLIC)
        w.accessLevel = WarpAccess.PRIVATE
        val change = MapMarkerPlan.updated(w, settings)
        assertEquals(w.id, change.remove)
        assertNull(change.add)
    }

    @Test
    fun unlockingAHiddenWaystoneAddsAMarker() {
        val w = warp(WarpAccess.PRIVATE)
        w.accessLevel = WarpAccess.PUBLIC
        assertSame(w, MapMarkerPlan.updated(w, settings).add)
    }

    @Test
    fun updatingAPrivateWaystoneStillClearsAnyStaleMarker() {
        val w = warp(WarpAccess.PRIVATE)
        assertEquals(w.id, MapMarkerPlan.updated(w, settings).remove)
    }

    @Test
    fun aDeletedWaystoneIsRemovedWhateverItsLevel() {
        for (level in WarpAccess.entries) {
            val w = warp(level)
            val change = MapMarkerPlan.deleted(w)
            assertEquals(w.id, change.remove, "$level")
            assertNull(change.add)
        }
    }

    @Test
    fun theLevelsInTheSettingsDecideWhatShows() {
        val onlyPrivate = MapSettings("Waystones", true, setOf(WarpAccess.PRIVATE), "", 20, false)
        assertNull(MapMarkerPlan.created(warp(WarpAccess.PUBLIC), onlyPrivate).add)
        assertEquals(1, MapMarkerPlan.reload(listOf(warp(WarpAccess.PRIVATE)), onlyPrivate).show.size)
    }

    @Test
    fun aReloadReAddsEveryEligibleWaystoneAndCountsTheHiddenOnes() {
        val shown = listOf(warp(WarpAccess.PUBLIC), warp(WarpAccess.GLOBAL))
        val plan = MapMarkerPlan.reload(shown + warp(WarpAccess.PRIVATE) + warp(WarpAccess.PRIVATE), settings)
        assertEquals(shown.map { it.id }, plan.show.map { it.id })
        assertEquals(2, plan.hidden)
    }

    @Test
    fun aReloadWithNoWaystonesAddsNothing() {
        val plan = MapMarkerPlan.reload(emptyList(), settings)
        assertEquals(0, plan.show.size + plan.hidden)
    }

    @Test
    fun aWorldLayerGetsOnlyItsOwnEligibleWaystones() {
        val here = warp(WarpAccess.PUBLIC)
        val elsewhere = warp(WarpAccess.PUBLIC, UUID.randomUUID())
        val hidden = warp(WarpAccess.PRIVATE)
        assertEquals(listOf(here.id), MapMarkerPlan.forWorld(listOf(here, elsewhere, hidden), world, settings).map { it.id })
    }

    @Test
    fun aWorldNobodyHasWaystonesInGetsNothing() {
        assertEquals(emptyList(), MapMarkerPlan.forWorld(listOf(warp(WarpAccess.PUBLIC)), UUID.randomUUID(), settings))
    }

    @Test
    fun noLevelsShownMeansEveryEventLeavesTheMapEmpty() {
        val none = MapSettings("Waystones", true, emptySet(), "", 20, false)
        val w = warp(WarpAccess.GLOBAL)
        assertNull(MapMarkerPlan.created(w, none).add)
        assertNull(MapMarkerPlan.updated(w, none).add)
        assertEquals(emptyList(), MapMarkerPlan.reload(listOf(w), none).show)
    }
}
