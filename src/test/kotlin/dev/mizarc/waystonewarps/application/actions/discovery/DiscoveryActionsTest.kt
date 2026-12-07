package dev.mizarc.waystonewarps.application.actions.discovery

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiscoveryActionsTest {
    private val owner = UUID.randomUUID()
    private val player = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val effects = TestWorldEffects()
    private val warp = testWarp(owner).also { repo.add(it) }

    private fun discover(who: UUID, id: UUID, favourite: Boolean = false) {
        discoveries.add(Discovery(id, who, Instant.now(), Instant.now(), favourite))
    }

    // DiscoverWarp

    @Test
    fun theFirstDiscoveryIsRecordedAndAnnounced() {
        assertTrue(DiscoverWarp(discoveries, effects).execute(player, warp.id))
        assertEquals(1, discoveries.discoveries.size)
        assertEquals(listOf("warpDiscovered"), effects.calls)
        assertFalse(discoveries.discoveries.single().isFavourite, "a new discovery starts as not a favourite")
    }

    @Test
    fun discoveringTheSameWarpTwiceChangesNothingAndStaysQuiet() {
        val discover = DiscoverWarp(discoveries, effects)
        discover.execute(player, warp.id)
        assertFalse(discover.execute(player, warp.id))
        assertEquals(1, discoveries.discoveries.size)
        assertEquals(listOf("warpDiscovered"), effects.calls, "no second notification")
    }

    @Test
    fun twoPlayersDiscoverTheSameWarpIndependently() {
        val discover = DiscoverWarp(discoveries, effects)
        assertTrue(discover.execute(player, warp.id))
        assertTrue(discover.execute(other, warp.id))
        assertEquals(setOf(player, other), GetWarpPlayerAccess(discoveries).execute(warp.id).toSet())
    }

    // RevokeDiscovery

    @Test
    fun revokingRemovesOnlyThatPlayersDiscoveryOfThatWarp() {
        val second = testWarp(owner).also { repo.add(it) }
        discover(player, warp.id); discover(other, warp.id); discover(player, second.id)
        assertTrue(RevokeDiscovery(discoveries).execute(player, warp.id))
        assertEquals(
            setOf(warp.id to other, second.id to player),
            discoveries.discoveries.map { it.warpId to it.playerId }.toSet()
        )
    }

    @Test
    fun revokingSomethingNeverDiscoveredReturnsFalse() {
        assertFalse(RevokeDiscovery(discoveries).execute(player, warp.id))
    }

    // Favourites

    @Test
    fun togglingFlipsTheFavouriteBackAndForth() {
        discover(player, warp.id)
        val toggle = ToggleFavouriteDiscovery(discoveries)
        val isFavourite = IsPlayerFavouriteWarp(discoveries)
        assertFalse(isFavourite.execute(player, warp.id))
        assertTrue(toggle.execute(player, warp.id))
        assertTrue(isFavourite.execute(player, warp.id))
        assertTrue(toggle.execute(player, warp.id))
        assertFalse(isFavourite.execute(player, warp.id))
    }

    @Test
    fun youCannotFavouriteAWarpYouHaveNotDiscovered() {
        assertFalse(ToggleFavouriteDiscovery(discoveries).execute(player, warp.id))
        assertFalse(IsPlayerFavouriteWarp(discoveries).execute(player, warp.id))
        assertTrue(discoveries.discoveries.isEmpty(), "a failed toggle must not create a discovery")
    }

    @Test
    fun favouritesBelongToTheirPlayerOnly() {
        discover(player, warp.id); discover(other, warp.id)
        ToggleFavouriteDiscovery(discoveries).execute(player, warp.id)
        assertTrue(IsPlayerFavouriteWarp(discoveries).execute(player, warp.id))
        assertFalse(IsPlayerFavouriteWarp(discoveries).execute(other, warp.id))
    }

    @Test
    fun onlyFavouritesAreListedAsFavourites() {
        val liked = testWarp(owner).also { repo.add(it) }
        val ignored = testWarp(owner).also { repo.add(it) }
        discover(player, liked.id, favourite = true)
        discover(player, ignored.id)
        discover(other, warp.id, favourite = true)
        assertEquals(listOf(liked.id), GetFavouritedWarpAccess(discoveries, repo).execute(player).map { it.id })
    }

    @Test
    fun aFavouriteWhoseWarpWasDeletedIsSkippedNotACrash() {
        discover(player, UUID.randomUUID(), favourite = true)
        assertTrue(GetFavouritedWarpAccess(discoveries, repo).execute(player).isEmpty())
    }

    @Test
    fun aFavouriteStaysAFavouriteWhenTheWarpGoesPrivate() {
        discover(player, warp.id, favourite = true)
        ToggleLock(repo, effects, TestCoOwners()).execute(owner, warp.id)
        assertEquals(WarpAccess.PRIVATE, warp.accessLevel)
        assertTrue(IsPlayerFavouriteWarp(discoveries).execute(player, warp.id), "the star must survive the lock")
        assertEquals(1, discoveries.discoveries.size, "the discovery itself must survive the lock")
    }

    @Test
    fun aFavouriteStillComesBackWhenThePrivateWarpIsMadePublicAgain() {
        discover(player, warp.id, favourite = true)
        val lock = ToggleLock(repo, effects, TestCoOwners())
        lock.execute(owner, warp.id)
        lock.execute(owner, warp.id)
        assertEquals(WarpAccess.PUBLIC, warp.accessLevel)
        assertEquals(listOf(warp.id), GetFavouritedWarpAccess(discoveries, repo).execute(player).map { it.id })
    }

    // GetPlayerWarpAccess

    @Test
    fun discoveredWarpsAreListedForTheirPlayerOnly() {
        discover(player, warp.id)
        val access = GetPlayerWarpAccess(discoveries, repo)
        assertEquals(listOf(warp.id), access.execute(player).map { it.id })
        assertTrue(access.execute(other).isEmpty())
    }

    @Test
    fun undiscoveredPublicWarpsAreNotListed() {
        assertTrue(GetPlayerWarpAccess(discoveries, repo).execute(player).isEmpty())
    }

    @Test
    fun globalWarpsAreListedWithoutDiscoveringThem() {
        val global = testWarp(owner).also { it.accessLevel = WarpAccess.GLOBAL; repo.add(it) }
        assertEquals(listOf(global.id), GetPlayerWarpAccess(discoveries, repo).execute(player).map { it.id })
    }

    @Test
    fun aDiscoveredGlobalWarpIsListedOnlyOnce() {
        val global = testWarp(owner).also { it.accessLevel = WarpAccess.GLOBAL; repo.add(it) }
        discover(player, global.id)
        assertEquals(listOf(global.id), GetPlayerWarpAccess(discoveries, repo).execute(player).map { it.id })
    }

    @Test
    fun aDiscoveryOfADeletedWarpIsSkipped() {
        discover(player, UUID.randomUUID())
        discover(player, warp.id)
        assertEquals(listOf(warp.id), GetPlayerWarpAccess(discoveries, repo).execute(player).map { it.id })
    }

    @Test
    fun hiddenWarpsAreLeftOutOfTheListsButKept() {
        val hidden = testWarp(owner).also { it.accessLevel = WarpAccess.GLOBAL; repo.add(it) }
        discover(player, warp.id)
        val isHidden: (dev.mizarc.waystonewarps.domain.warps.Warp) -> Boolean = { it.id == hidden.id }
        assertEquals(listOf(warp.id), GetPlayerWarpAccess(discoveries, repo, isHidden).execute(player).map { it.id })
        discoveries.discoveries.firstOrNull { it.warpId == warp.id }?.isFavourite = true
        assertEquals(listOf(warp.id), GetFavouritedWarpAccess(discoveries, repo, { false }).execute(player).map { it.id })
        assertTrue(GetFavouritedWarpAccess(discoveries, repo, { it.id == warp.id }).execute(player).isEmpty())
        assertEquals(2, repo.warps.size, "nothing is deleted")
    }

    // GetWarpPlayerAccess

    @Test
    fun aWarpWithNoDiscoverersHasNoPlayers() {
        assertTrue(GetWarpPlayerAccess(discoveries).execute(warp.id).isEmpty())
    }
}
