package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDeletedWarps
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpGroups
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.TestWorlds
import dev.mizarc.waystonewarps.application.actions.world.BreakWarpBlock
import dev.mizarc.waystonewarps.application.results.BreakWarpResult
import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Soft-delete: what the trash keeps, what a restore puts back and what it refuses. */
class SoftDeleteTest {
    private val owner = UUID.randomUUID()
    private val admin = UUID.randomUUID()
    private val friend = UUID.randomUUID()
    private val helper = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val spot = Position3D(5, 64, 5)
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()
    private val audit = TestAuditLog()
    private val trash = TestDeletedWarps()
    private val groups = TestWarpGroups()
    private val worlds = TestWorlds()
    private var days = 7
    private var now = Instant.parse("2026-06-01T00:00:00Z")

    private val archive = WarpArchive(trash, coOwners, whitelists, discoveries, { days }, { now })
    private val delete = DeleteWarp(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, audit, archive)
    private val breaker = BreakWarpBlock(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications,
        audit = audit, archive = archive)
    private val restore = RestoreWarp(trash, repo, worlds, coOwners, whitelists, discoveries, groups, effects, effects, effects, effects,
        audit) { now }
    private val find = FindDeletedWarps(trash)

    /** A waystone with a co-owner (some permissions), a whitelisted player and two discoveries. */
    private fun busyWarp(name: String = "Home", at: Position3D = spot): Warp {
        val warp = testWarpAt(owner, at, world, name)
        warp.paidCost = "ITEM|DIAMOND||3|0"
        repo.add(warp)
        coOwners.grant(warp.id, helper)
        coOwners.setPermissions(warp.id, helper, CoOwnerPermissions.of(CoOwnerPermission.ICON, CoOwnerPermission.MOVE))
        whitelists.add(Whitelist(warp.id, friend))
        discoveries.add(Discovery(warp.id, owner, Instant.parse("2026-01-01T00:00:00Z")))
        discoveries.add(Discovery(warp.id, friend, Instant.parse("2026-02-02T00:00:00Z"), Instant.parse("2026-03-03T00:00:00Z"), true))
        return warp
    }

    // --- Archiving ---

    @Test
    fun anAdminDeleteKeepsTheWaystoneAndEverythingThatHungOnIt() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)

        assertNull(repo.getById(warp.id))
        val entry = assertNotNull(trash.getById(warp.id))
        assertEquals(DeleteReason.ADMIN_DELETE, entry.reason)
        assertEquals(admin, entry.deletedBy)
        assertEquals(now, entry.deletedAt)
        assertEquals("Home", entry.warp.name)
        assertEquals("ITEM|DIAMOND||3|0", entry.warp.paidCost, "the snapshot is as it was; only a restore clears it")
        assertEquals(listOf(helper), entry.coOwners.map { it.playerId })
        assertEquals(CoOwnerPermissions.of(CoOwnerPermission.ICON, CoOwnerPermission.MOVE), entry.coOwners.single().permissions)
        assertEquals(listOf(friend), entry.whitelist, "co-owners are not archived as whitelisted players")
        val favourite = entry.discoveries.single { it.playerId == friend }
        assertTrue(favourite.isFavourite)
        assertEquals(Instant.parse("2026-03-03T00:00:00Z"), favourite.lastVisitedTime)
        assertEquals(2, entry.discoveries.size)
    }

    @Test
    fun theThirdHitOfAPlayerBreakKeepsItToo() {
        val warp = busyWarp()
        breaker.execute(spot, world, owner); breaker.execute(spot, world, owner)
        assertIs<BreakWarpResult.Success>(breaker.execute(spot, world, owner))

        val entry = assertNotNull(trash.getById(warp.id))
        assertEquals(DeleteReason.PLAYER_BREAK, entry.reason)
        assertEquals(owner, entry.deletedBy)
        assertEquals(listOf(helper), entry.coOwners.map { it.playerId })
    }

    @Test
    fun breakingOnlyCountsDownUntilTheLastHitAndKeepsNothingBefore() {
        val warp = busyWarp()
        breaker.execute(spot, world, owner)
        assertNull(trash.getById(warp.id))
    }

    @Test
    fun withSoftDeleteOffNothingIsKept() {
        days = 0
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        assertTrue(trash.entries.isEmpty())
        assertNull(repo.getById(warp.id), "it is deleted exactly as before")
    }

    @Test
    fun theInactiveCleanupGetsItsOwnReasonAndAuditAction() {
        val warp = busyWarp()
        delete.execute(warp.id, null, DeleteReason.INACTIVE)
        assertEquals(DeleteReason.INACTIVE, trash.getById(warp.id)?.reason)
        assertEquals(AuditAction.INACTIVE_REMOVE, audit.records.last().action)
    }

    @Test
    fun aTrashThatFailsNeverStopsTheDeletion() {
        val warp = busyWarp()
        trash.failOnAdd = IllegalStateException("disk full")
        assertNotNull(delete.execute(warp.id, admin))
        assertNull(repo.getById(warp.id))
        assertTrue(trash.entries.isEmpty())
    }

    @Test
    fun deletingTheSameWaystoneTwiceKeepsTheNewerEntry() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        now = now.plusSeconds(60)
        restore.execute(warp.id, admin)
        now = now.plusSeconds(60)
        delete.execute(warp.id, admin)
        assertEquals(1, trash.entries.size)
        assertEquals(now, trash.getById(warp.id)?.deletedAt)
    }

    // --- Restoring ---

    @Test
    fun aRestoreBringsBackTheWaystoneWithEverything() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        effects.calls.clear()

        val result = assertIs<RestoreWarpResult.Success>(restore.execute(warp.id, admin))

        assertFalse(result.renamed)
        val back = assertNotNull(repo.getById(warp.id))
        assertEquals("Home", back.name)
        assertEquals(spot, back.position)
        assertEquals(owner, back.playerId)
        assertNull(back.paidCost, "the refund was paid when it was deleted, so a second break must not pay again")
        assertTrue(coOwners.isCoOwner(warp.id, helper))
        assertEquals(CoOwnerPermissions.of(CoOwnerPermission.ICON, CoOwnerPermission.MOVE), coOwners.permissionsOf(warp.id, helper))
        assertEquals(listOf(friend), whitelists.getByWarp(warp.id).filter { it != helper })
        val theirs = assertNotNull(discoveries.getByWarpAndPlayer(warp.id, friend))
        assertTrue(theirs.isFavourite)
        assertEquals(Instant.parse("2026-03-03T00:00:00Z"), theirs.lastVisitedTime)
        assertNotNull(discoveries.getByWarpAndPlayer(warp.id, owner))
        assertNull(trash.getById(warp.id), "it leaves the trash")
        assertEquals(listOf("spawnStructure", "spawnParticles", "spawnHologram", "warpCreated"), effects.calls)
        val logged = audit.records.last()
        assertEquals(AuditAction.RESTORE, logged.action)
        assertEquals(admin, logged.actor)
    }

    @Test
    fun theOwnerIsMadeToHaveDiscoveredItEvenIfTheListLostThem() {
        val warp = busyWarp()
        discoveries.discoveries.removeAll { it.playerId == owner }
        delete.execute(warp.id, admin)
        restore.execute(warp.id, admin)
        assertNotNull(discoveries.getByWarpAndPlayer(warp.id, owner))
    }

    @Test
    fun aTakenNameGetsRestoredAndThenANumber() {
        val first = busyWarp("Home", Position3D(0, 64, 0))
        val second = busyWarp("Home", Position3D(20, 64, 0))
        delete.execute(first.id, admin)
        delete.execute(second.id, admin)
        busyWarp("Home", Position3D(9, 64, 9)) // the owner built another one with that name since

        val one = assertIs<RestoreWarpResult.Success>(restore.execute(first.id, admin))
        assertTrue(one.renamed)
        assertEquals("Home (restored)", one.warp.name)
        val two = assertIs<RestoreWarpResult.Success>(restore.execute(second.id, admin))
        assertEquals("Home (restored 2)", two.warp.name)
    }

    @Test
    fun aMissingWorldKeepsTheWaystoneInTheTrash() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        worlds.invalid = setOf(world)
        assertEquals(RestoreWarpResult.WorldMissing, restore.execute(warp.id, admin))
        assertNotNull(trash.getById(warp.id))
        assertNull(repo.getById(warp.id))
    }

    @Test
    fun aWaystoneAlreadyAtThatSpotBlocksTheRestore() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        val squatter = testWarpAt(friend, spot, world, "New").also { repo.add(it) }

        val result = assertIs<RestoreWarpResult.PositionTaken>(restore.execute(warp.id, admin))
        assertEquals(squatter, result.existing)
        assertNotNull(trash.getById(warp.id))
    }

    @Test
    fun aGroupThatNoLongerExistsIsDroppedAndOneThatDoesStays() {
        val group = WarpGroup(UUID.randomUUID(), owner, "Hub")
        groups.add(group)
        val kept = busyWarp("A", Position3D(1, 64, 1)).also { it.groupId = group.id }
        val dropped = busyWarp("B", Position3D(2, 64, 2)).also { it.groupId = UUID.randomUUID() }
        delete.execute(kept.id, admin); delete.execute(dropped.id, admin)

        restore.execute(kept.id, admin); restore.execute(dropped.id, admin)

        assertEquals(group.id, repo.getById(kept.id)?.groupId)
        assertNull(repo.getById(dropped.id)?.groupId)
    }

    @Test
    fun aFailedRestoreIsUndoneAndTheEntryStays() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        effects.failOnSpawnStructure = IllegalStateException("no chunk")

        assertEquals(RestoreWarpResult.Failed, restore.execute(warp.id, admin))

        assertNull(repo.getById(warp.id))
        assertTrue(coOwners.coOwnersOf(warp.id).isEmpty())
        assertTrue(whitelists.getByWarp(warp.id).isEmpty())
        assertTrue(discoveries.getByWarp(warp.id).isEmpty())
        assertNotNull(trash.getById(warp.id), "it can be tried again")
        assertTrue(audit.records.none { it.action == AuditAction.RESTORE })
    }

    @Test
    fun aRepositoryThatRefusesTheWaystoneIsAFailureToo() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        repo.failOnAdd = IllegalStateException("database closed")
        assertEquals(RestoreWarpResult.Failed, restore.execute(warp.id, admin))
        assertNotNull(trash.getById(warp.id))
    }

    @Test
    fun anUnknownIdIsNotFound() {
        assertEquals(RestoreWarpResult.NotFound, restore.execute(UUID.randomUUID(), admin))
    }

    // --- Expiry and lookups ---

    @Test
    fun entriesPastTheRetentionAreDeletedAndNewerOnesStay() {
        val old = busyWarp("Old", Position3D(1, 64, 1))
        val recent = busyWarp("Recent", Position3D(2, 64, 2))
        delete.execute(old.id, admin)
        now = now.plus(Duration.ofDays(6))
        delete.execute(recent.id, admin)
        now = now.plus(Duration.ofDays(2)) // old is 8 days in the trash, recent 2

        assertEquals(1, archive.purgeExpired())
        assertNull(trash.getById(old.id))
        assertNotNull(trash.getById(recent.id))
    }

    @Test
    fun nothingExpiresWhileSoftDeleteIsOff() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        days = 0
        now = now.plus(Duration.ofDays(4000))
        assertEquals(0, archive.purgeExpired())
        assertNotNull(trash.getById(warp.id), "what is there can still be restored")
    }

    @Test
    fun minusOneKeepsDeletedWaystonesForEver() {
        days = -1
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        assertNotNull(trash.getById(warp.id), "-1 still archives")
        now = now.plus(Duration.ofDays(5000))
        assertEquals(0, archive.purgeExpired(), "and never expires them")
        assertNotNull(trash.getById(warp.id))
    }

    @Test
    fun theTrashIsListedNewestFirstAndByOwner() {
        val a = busyWarp("A", Position3D(1, 64, 1))
        val b = testWarpAt(friend, Position3D(2, 64, 2), world, "B").also { repo.add(it) }
        delete.execute(a.id, admin)
        now = now.plusSeconds(10)
        delete.execute(b.id, admin)

        assertEquals(listOf(b.id, a.id), find.all().map { it.id })
        assertEquals(listOf(a.id), find.byOwner(owner).map { it.id })
    }

    @Test
    fun anIdPrefixFindsOneEntryAndRefusesShortOrAmbiguousOnes() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        val text = warp.id.toString()
        assertEquals(FindDeletedWarps.IdMatch.Found(trash.getById(warp.id)!!), find.byIdPrefix(text.take(8).uppercase()))
        assertEquals(FindDeletedWarps.IdMatch.None, find.byIdPrefix(text.take(FindDeletedWarps.MIN_LENGTH - 1)))
        assertEquals(FindDeletedWarps.IdMatch.None, find.byIdPrefix("zzzzzzzz"))
    }

    // --- The spot check before a restore ---

    @Test
    fun aBuildAtTheSpotStopsACheckedRestoreAndLeavesTheEntryInTheTrash() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        effects.spotBlocker = "OAK_PLANKS"
        var result: RestoreWarpResult? = null
        restore.executeChecked(warp.id, admin, force = false) { result = it }
        assertEquals(RestoreWarpResult.SpotOccupied("OAK_PLANKS"), result)
        assertNull(repo.getById(warp.id))
        assertNotNull(trash.getById(warp.id))
    }

    @Test
    fun forceRestoresEvenWhenSomethingStandsThere() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        effects.spotBlocker = "OAK_PLANKS"
        var result: RestoreWarpResult? = null
        restore.executeChecked(warp.id, admin, force = true) { result = it }
        assertIs<RestoreWarpResult.Success>(result)
        assertNotNull(repo.getById(warp.id))
    }

    @Test
    fun aClearSpotRestoresNormallyAndAnUnknownIdIsNotFound() {
        val warp = busyWarp()
        delete.execute(warp.id, admin)
        var result: RestoreWarpResult? = null
        restore.executeChecked(warp.id, admin, force = false) { result = it }
        assertIs<RestoreWarpResult.Success>(result)
        restore.executeChecked(UUID.randomUUID(), admin, force = false) { result = it }
        assertEquals(RestoreWarpResult.NotFound, result)
    }
}
