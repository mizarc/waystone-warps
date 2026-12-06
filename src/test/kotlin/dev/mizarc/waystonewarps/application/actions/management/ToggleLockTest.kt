package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Access level is who can use a waystone, and GLOBAL is the admin-only one. */
class ToggleLockTest {
    private val owner = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val effects = TestWorldEffects()
    private val coOwners = TestCoOwners()
    private val action = ToggleLock(repo, effects, coOwners)
    private val warp = testWarp(owner).also { repo.add(it) }

    @Test
    fun ordinaryPlayersToggleBetweenPublicAndPrivateAndNeverReachGlobal() {
        assertEquals(WarpAccess.PUBLIC, warp.accessLevel)
        assertTrue(action.execute(owner, warp.id).isSuccess)
        assertEquals(WarpAccess.PRIVATE, warp.accessLevel)
        assertTrue(action.execute(owner, warp.id).isSuccess)
        assertEquals(WarpAccess.PUBLIC, warp.accessLevel)
    }

    @Test
    fun changingTheAccessLevelRefreshesTheHologramSoPrivateOnesDropTheirCoordinates() {
        val withHologram = ToggleLock(repo, effects, coOwners, effects)
        withHologram.execute(owner, warp.id)
        assertTrue("updateHologram" in effects.calls, "the hologram has to be rebuilt when the waystone turns private")
    }

    @Test
    fun adminsCycleThroughAllThree() {
        val seen = (1..3).map { action.execute(owner, warp.id, canSetServer = true); warp.accessLevel }
        assertEquals(listOf(WarpAccess.PRIVATE, WarpAccess.GLOBAL, WarpAccess.PUBLIC), seen)
    }

    @Test
    fun aGlobalWaystoneCannotBeChangedByItsOwnerWithoutTheServerPermission() {
        warp.accessLevel = WarpAccess.GLOBAL
        assertFalse(action.execute(owner, warp.id).isSuccess)
        assertEquals(WarpAccess.GLOBAL, warp.accessLevel)
        assertTrue(effects.calls.isEmpty())
    }

    @Test
    fun strangersCannotToggleButCoOwnersAndAdminsCan() {
        val stranger = UUID.randomUUID()
        assertFalse(action.execute(stranger, warp.id).isSuccess)
        assertEquals(WarpAccess.PUBLIC, warp.accessLevel)
        coOwners.grant(warp.id, stranger)
        assertTrue(action.execute(stranger, warp.id).isSuccess)
        assertTrue(action.execute(UUID.randomUUID(), warp.id, bypassOwnership = true).isSuccess)
    }

    @Test
    fun unknownWarpFailsAndAChangePublishesTheOldAndNewState() {
        assertFalse(action.execute(owner, UUID.randomUUID()).isSuccess)
        action.execute(owner, warp.id)
        val (old, new) = effects.lastModified!!
        assertEquals(WarpAccess.PUBLIC, old.accessLevel)
        assertEquals(WarpAccess.PRIVATE, new.accessLevel)
    }
}
