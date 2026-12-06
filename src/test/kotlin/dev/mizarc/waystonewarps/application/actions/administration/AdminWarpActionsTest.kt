package dev.mizarc.waystonewarps.application.actions.administration

import IconMeta
import IconMeta
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The admin tools: finding, deleting and giving away waystones. */
class AdminWarpActionsTest {
    private val owner = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()

    private val find = FindWarps(repo)
    private val delete = DeleteWarp(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications)
    private val transfer = TransferWarp(repo, coOwners, discoveries, effects)

    private fun add(name: String, x: Int = 0, ownerId: UUID = owner, inWorld: UUID = world) =
        testWarpAt(ownerId, Position3D(x, 64, 0), inWorld, name).also { repo.add(it) }

    // --- FindWarps ---

    @Test
    fun byOwnerListsOnlyThatPlayersWaystonesAlphabetically() {
        add("Zed"); add("Apple"); add("Theirs", ownerId = other)
        assertEquals(listOf("Apple", "Zed"), find.byOwner(owner).map { it.name })
    }

    @Test
    fun nearListsWithinTheRadiusInTheSameWorldClosestFirst() {
        add("Far", 80); add("Near", 5); add("Middle", 30); add("Elsewhere", 1, inWorld = UUID.randomUUID())
        val found = find.near(WorldPoint(world, 0.5, 64.5, 0.5), 50.0)
        assertEquals(listOf("Near", "Middle"), found.map { it.first.name })
        assertTrue(found[0].second < found[1].second)
    }

    @Test
    fun anIdPrefixFindsOneWaystoneIgnoringCapitalsAndDashes() {
        val warp = add("Home")
        val text = warp.id.toString()
        assertEquals(FindWarps.IdMatch.Found(warp), find.byIdPrefix(text.take(8).uppercase()))
        assertEquals(FindWarps.IdMatch.Found(warp), find.byIdPrefix(text))
        assertEquals(FindWarps.IdMatch.Found(warp), find.byIdPrefix(text.replace("-", "")))
    }

    @Test
    fun aTooShortOrUnknownPrefixFindsNothing() {
        val warp = add("Home")
        assertEquals(FindWarps.IdMatch.None, find.byIdPrefix(warp.id.toString().take(FindWarps.MIN_LENGTH - 1)))
        assertEquals(FindWarps.IdMatch.None, find.byIdPrefix(""))
        assertEquals(FindWarps.IdMatch.None, find.byIdPrefix("zzzzzzzz"))
    }

    @Test
    fun aPrefixThatMatchesTwoWaystonesIsAmbiguous() {
        // Two waystones whose ids start the same way cannot be made by chance, so the ids are chosen
        val first = Warp(
            UUID.fromString("abcd0000-0000-0000-0000-000000000001"), owner, Instant.now(), "One", world,
            Position3D(1, 1, 1), "LODESTONE", IconMeta(), "STONE", WarpAccess.PUBLIC)
        val second = Warp(
            UUID.fromString("abcd0000-0000-0000-0000-000000000002"), owner, Instant.now(), "Two", world,
            Position3D(2, 1, 1), "LODESTONE", IconMeta(), "STONE", WarpAccess.PUBLIC)
        repo.add(first); repo.add(second)
        assertEquals(FindWarps.IdMatch.Ambiguous(2), find.byIdPrefix("abcd0000"))
        assertEquals(FindWarps.IdMatch.Found(first), find.byIdPrefix("abcd0000-0000-0000-0000-000000000001"))
    }

    // --- DeleteWarp ---

    @Test
    fun deleteRemovesTheWaystoneAndEverythingAttachedToIt() {
        val warp = add("Home"); val keep = add("Keep", 9)
        for (w in listOf(warp, keep)) {
            discoveries.add(Discovery(w.id, other, Instant.now()))
            whitelists.add(Whitelist(w.id, other))
            coOwners.grant(w.id, other)
            notifications.setEnabled(w.id, other, true)
        }
        assertEquals(warp, delete.execute(warp.id))
        assertNull(repo.getById(warp.id))
        assertTrue(discoveries.getByWarp(warp.id).isEmpty() && whitelists.getByWarp(warp.id).isEmpty())
        assertTrue(coOwners.coOwnersOf(warp.id).isEmpty())
        assertTrue(!notifications.isEnabledFor(warp.id, other))
        assertEquals(listOf("revertStructure", "removeParticles", "removeHologram", "warpDeleted"), effects.calls)
        assertNotNull(repo.getById(keep.id))
        assertEquals(1, discoveries.getByWarp(keep.id).size)
        assertEquals(listOf(other), coOwners.coOwnersOf(keep.id))
    }

    @Test
    fun deletingAnUnknownWaystoneDoesNothing() {
        assertNull(delete.execute(UUID.randomUUID()))
        assertTrue(effects.calls.isEmpty())
    }

    // --- TransferWarp ---

    @Test
    fun transferChangesTheOwnerClearsWhatTheOldOwnerPaidAndKeepsTheRest() {
        val warp = add("Home")
        warp.paidCost = "ITEM|DIAMOND||5.0|"
        warp.skinPaidCost = "ITEM|STONE||1.0||$owner"
        warp.block = "STONE"
        coOwners.grant(warp.id, other)
        coOwners.grant(warp.id, UUID.randomUUID())

        val result = assertIs<TransferWarpResult.Success>(transfer.execute(warp.id, other))
        assertEquals(owner, result.previousOwnerId)
        val saved = repo.getById(warp.id)!!
        assertEquals(other, saved.playerId)
        assertNull(saved.paidCost, "the new owner paid nothing, so there is nothing to refund them")
        assertEquals("ITEM|STONE||1.0||$owner", saved.skinPaidCost)
        assertEquals("Home", saved.name)
        assertEquals("STONE", saved.block)
        assertTrue(!coOwners.isCoOwner(warp.id, other), "an owner is not also a co-owner")
        assertEquals(1, coOwners.coOwnersOf(warp.id).size, "other co-owners stay")
        assertNotNull(discoveries.getByWarpAndPlayer(warp.id, other), "the new owner has it in their lists")
        assertEquals(owner, effects.lastModified!!.first.playerId)
        assertEquals(other, effects.lastModified!!.second.playerId)
    }

    @Test
    fun transferDoesNotAddASecondDiscoveryForAnOwnerWhoHasOne() {
        val warp = add("Home")
        discoveries.add(Discovery(warp.id, other, Instant.now()))
        transfer.execute(warp.id, other)
        assertEquals(1, discoveries.getByWarp(warp.id).count { it.playerId == other })
    }

    @Test
    fun transferToTheSameOwnerOrAnUnknownWaystoneChangesNothing() {
        val warp = add("Home")
        assertEquals(TransferWarpResult.SameOwner, transfer.execute(warp.id, owner))
        assertEquals(TransferWarpResult.WarpNotFound, transfer.execute(UUID.randomUUID(), other))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
        assertTrue(effects.calls.isEmpty())
    }

    @Test
    fun transferIsRefusedWhenTheNewOwnerAlreadyHasAWaystoneWithThatName() {
        val warp = add("Home")
        repo.add(testWarp(other, "Home"))
        assertEquals(TransferWarpResult.NameTaken, transfer.execute(warp.id, other))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
    }
}
