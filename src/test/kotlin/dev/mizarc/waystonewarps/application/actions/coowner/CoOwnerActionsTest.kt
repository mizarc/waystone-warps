package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Co-owners can manage a waystone, so who can grant and revoke the role matters. */
class CoOwnerActionsTest {
    private val owner = UUID.randomUUID()
    private val friend = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val coOwners = TestCoOwners()
    private val discoveries = TestDiscoveries()
    private val notifications = TestNotifications()
    private val add = AddCoOwner(coOwners, repo, discoveries)
    private val remove = RemoveCoOwner(coOwners, repo, notifications)
    private val warp = testWarp(owner).also { repo.add(it) }

    private fun discover(player: UUID) = discoveries.add(Discovery(warp.id, player, Instant.now()))

    @Test
    fun addingNeedsTheTargetToHaveDiscoveredTheWaystone() {
        assertEquals(CoOwnerResult.NOT_DISCOVERED, add.execute(owner, warp.id, friend))
        assertFalse(coOwners.isCoOwner(warp.id, friend))
        discover(friend)
        assertEquals(CoOwnerResult.SUCCESS, add.execute(owner, warp.id, friend))
        assertTrue(coOwners.isCoOwner(warp.id, friend))
    }

    @Test
    fun onlyTheOwnerOrAnAdminCanAdd() {
        discover(friend)
        assertEquals(CoOwnerResult.NOT_AUTHORIZED, add.execute(UUID.randomUUID(), warp.id, friend))
        coOwners.grant(warp.id, UUID.randomUUID().also { discover(it) })
        val existing = coOwners.coOwnersOf(warp.id).single()
        assertEquals(CoOwnerResult.NOT_AUTHORIZED, add.execute(existing, warp.id, friend), "a co-owner cannot appoint more")
        assertEquals(CoOwnerResult.SUCCESS, add.execute(UUID.randomUUID(), warp.id, friend, bypassOwnership = true))
    }

    @Test
    fun addEdgeCases() {
        assertEquals(CoOwnerResult.WARP_NOT_FOUND, add.execute(owner, UUID.randomUUID(), friend))
        assertEquals(CoOwnerResult.TARGET_IS_OWNER, add.execute(owner, warp.id, owner))
        discover(friend)
        add.execute(owner, warp.id, friend)
        assertEquals(CoOwnerResult.ALREADY_CO_OWNER, add.execute(owner, warp.id, friend))
        assertEquals(1, coOwners.coOwnersOf(warp.id).size)
    }

    @Test
    fun removingRevokesTheRoleAndTheNotificationSetting() {
        coOwners.grant(warp.id, friend)
        notifications.setEnabled(warp.id, friend, true)
        assertEquals(CoOwnerResult.SUCCESS, remove.execute(owner, warp.id, friend))
        assertFalse(coOwners.isCoOwner(warp.id, friend))
        assertFalse(notifications.isEnabledFor(warp.id, friend), "only owners and co-owners keep discovery notifications")
    }

    @Test
    fun removeEdgeCases() {
        assertEquals(CoOwnerResult.WARP_NOT_FOUND, remove.execute(owner, UUID.randomUUID(), friend))
        assertEquals(CoOwnerResult.NOT_CO_OWNER, remove.execute(owner, warp.id, friend))
        coOwners.grant(warp.id, friend)
        assertEquals(CoOwnerResult.NOT_AUTHORIZED, remove.execute(friend, warp.id, friend), "co-owners cannot remove themselves or others")
        assertTrue(coOwners.isCoOwner(warp.id, friend))
        assertEquals(CoOwnerResult.SUCCESS, remove.execute(UUID.randomUUID(), warp.id, friend, bypassOwnership = true))
    }
}
