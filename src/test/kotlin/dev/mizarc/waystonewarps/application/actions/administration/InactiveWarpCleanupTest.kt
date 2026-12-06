package dev.mizarc.waystonewarps.application.actions.administration

import IconMeta
import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDeletedWarps
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestPendingRefunds
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The inactive-owner cleanup: what it reads, and what FLAG, GLOBAL and REMOVE do (and refuse to do). */
class InactiveWarpCleanupTest {
    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val owner = UUID.randomUUID()
    private val helper = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()
    private val audit = TestAuditLog()
    private val trash = TestDeletedWarps()
    private val payments = TestPayments().also { it.online = false }
    private val pending = TestPendingRefunds()
    private val online = HashSet<UUID>()
    private var trashDays = 0

    private val archive = WarpArchive(trash, coOwners, whitelists, discoveries, { trashDays }, { now })
    private val delete = DeleteWarp(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, audit, archive)
    private val refund = RefundExtraWarpCost(payments, TestConfig(), pending)
    private val exempt = HashSet<UUID>()
    private var cap = 0
    private val cleanup = InactiveWarpCleanup(repo, coOwners, discoveries, delete, refund, effects, effects, audit,
        isOnline = { it in online }, exempt = { exempt }, maxRemovals = { cap }, clock = { now })

    private fun daysAgo(days: Long): Instant = now.minus(Duration.ofDays(days))

    private fun addWarp(by: UUID = owner, access: WarpAccess = WarpAccess.PRIVATE, paid: String? = null): Warp {
        val warp = Warp(UUID.randomUUID(), by, daysAgo(400), "W" + UUID.randomUUID(), world, Position3D((0..9999).random(), 64, 0),
            "LODESTONE", IconMeta(), "LODESTONE", access)
        warp.paidCost = paid
        repo.add(warp)
        return warp
    }

    /** Finds everything that has been gone [limit] days, treating all people as last seen [away] days ago. */
    private fun found(limit: Int = 30, away: Long = 90) =
        cleanup.find(cleanup.snapshot(), limit) { daysAgo(away) }

    // snapshot

    @Test
    fun theSnapshotHoldsTheOwnerCoOwnersAndTheLatestActivity() {
        val warp = addWarp()
        coOwners.grant(warp.id, helper)
        discoveries.add(Discovery(warp.id, owner, daysAgo(300), daysAgo(120), false))
        discoveries.add(Discovery(warp.id, UUID.randomUUID(), daysAgo(50), daysAgo(40), false))
        val entry = cleanup.snapshot().single()
        assertEquals(setOf(owner, helper), entry.people)
        assertEquals(daysAgo(40), entry.lastWaystoneActivity)
    }

    @Test
    fun aRecentDiscoveryCountsAsActivityOnTheWaystone() {
        val warp = addWarp()
        discoveries.add(Discovery(warp.id, UUID.randomUUID(), daysAgo(2), daysAgo(200), false))
        assertEquals(daysAgo(2), cleanup.snapshot().single().lastWaystoneActivity)
        assertTrue(found().isEmpty())
    }

    // FLAG

    @Test
    fun flagOnlyLogsAndChangesNothing() {
        val warp = addWarp(access = WarpAccess.PRIVATE)
        val outcome = cleanup.apply(found(), InactiveAction.FLAG, 30)
        assertEquals(InactiveWarpCleanup.Outcome(flagged = 1, newlyFlagged = 1), outcome)
        assertEquals(WarpAccess.PRIVATE, repo.getById(warp.id)!!.accessLevel)
        assertEquals(listOf(AuditAction.INACTIVE_FLAG), audit.records.map { it.action })
        assertNull(audit.records.single().actor, "no admin did this")
    }

    @Test
    fun aWaystoneIsFlaggedOnlyOnceAcrossRuns() {
        addWarp()
        cleanup.apply(found(), InactiveAction.FLAG, 30)
        val second = cleanup.apply(found(), InactiveAction.FLAG, 30)
        assertEquals(1, second.flagged)
        assertEquals(0, second.newlyFlagged)
        assertEquals(1, audit.records.size)
    }

    @Test
    fun aWaystoneThatCameBackAndWentQuietAgainIsFlaggedAgain() {
        val warp = addWarp()
        cleanup.apply(found(), InactiveAction.FLAG, 30)
        // A run in which it is not inactive forgets it
        cleanup.apply(emptyList(), InactiveAction.FLAG, 30)
        assertEquals(1, cleanup.apply(found(), InactiveAction.FLAG, 30).newlyFlagged)
        assertEquals(2, audit.records.count { it.warpId == warp.id })
    }

    // GLOBAL

    @Test
    fun globalMakesItGlobalAndTellsEveryone() {
        val warp = addWarp(access = WarpAccess.PRIVATE)
        val outcome = cleanup.apply(found(), InactiveAction.GLOBAL, 30)
        assertEquals(1, outcome.madeGlobal)
        assertEquals(WarpAccess.GLOBAL, repo.getById(warp.id)!!.accessLevel)
        assertTrue("updateHologram" in effects.calls)
        assertEquals(WarpAccess.PRIVATE, effects.lastModified!!.first.accessLevel)
        assertEquals(WarpAccess.GLOBAL, effects.lastModified!!.second.accessLevel)
        val record = audit.records.single()
        assertEquals(AuditAction.INACTIVE_GLOBAL, record.action)
        assertTrue("PRIVATE -> GLOBAL" in record.details)
    }

    @Test
    fun aWaystoneThatIsAlreadyGlobalIsLeftAlone() {
        addWarp(access = WarpAccess.GLOBAL)
        val outcome = cleanup.apply(found(), InactiveAction.GLOBAL, 30)
        assertEquals(InactiveWarpCleanup.Outcome(), outcome)
        assertTrue(audit.records.isEmpty())
        assertTrue(effects.calls.isEmpty())
    }

    // REMOVE

    @Test
    fun removeDeletesItLogsItAndQueuesTheOwnersRefund() {
        val warp = addWarp(paid = "ITEM|DIAMOND||5.0|")
        val outcome = cleanup.apply(found(), InactiveAction.REMOVE, 30)
        assertEquals(1, outcome.removed)
        assertNull(repo.getById(warp.id))
        assertEquals(listOf(AuditAction.INACTIVE_REMOVE), audit.records.map { it.action })
        assertEquals(1, pending.waiting[owner]?.size, "the owner is offline, so the refund waits for their next join")
        assertTrue(payments.refunded.isEmpty())
    }

    @Test
    fun removeKeepsItInTheTrashWhenSoftDeleteIsOn() {
        trashDays = 14
        val warp = addWarp()
        coOwners.grant(warp.id, helper)
        cleanup.apply(found(), InactiveAction.REMOVE, 30)
        val kept = assertNotNull(trash.getById(warp.id))
        assertEquals(DeleteReason.INACTIVE, kept.reason)
        assertNull(kept.deletedBy)
    }

    @Test
    fun removeKeepsNothingWhenSoftDeleteIsOff() {
        val warp = addWarp()
        cleanup.apply(found(), InactiveAction.REMOVE, 30)
        assertNull(trash.getById(warp.id))
    }

    @Test
    fun aFreeWaystoneRefundsNothing() {
        addWarp(paid = null)
        cleanup.apply(found(), InactiveAction.REMOVE, 30)
        assertTrue(pending.waiting.isEmpty())
    }

    // Safety

    @Test
    fun anOwnerWhoIsOnlineNowIsNeverTouched() {
        val warp = addWarp()
        val items = found()
        online += owner
        val outcome = cleanup.apply(items, InactiveAction.REMOVE, 30)
        assertEquals(1, outcome.skipped)
        assertNotNull(repo.getById(warp.id))
        assertTrue(audit.records.isEmpty())
    }

    @Test
    fun aCoOwnerWhoIsOnlineNowIsNeverTouchedEither() {
        val warp = addWarp()
        coOwners.grant(warp.id, helper)
        val items = found()
        online += helper
        assertEquals(1, cleanup.apply(items, InactiveAction.GLOBAL, 30).skipped)
        assertEquals(WarpAccess.PRIVATE, repo.getById(warp.id)!!.accessLevel)
    }

    @Test
    fun aWaystoneThatWasGivenAwayOrDeletedSinceTheScanIsSkipped() {
        val given = addWarp()
        val gone = addWarp()
        val items = found()
        given.playerId = UUID.randomUUID()
        repo.remove(gone.id)
        val outcome = cleanup.apply(items, InactiveAction.REMOVE, 30)
        assertEquals(2, outcome.skipped)
        assertEquals(0, outcome.removed)
        assertNotNull(repo.getById(given.id))
    }

    @Test
    fun oneFailureDoesNotStopTheRest() {
        addWarp()
        addWarp()
        val failing = object : AuditLog {
            var calls = 0
            override fun record(action: AuditAction, warp: Warp, actor: UUID?, details: String) {
                if (calls++ == 0) throw RuntimeException("disk full")
            }
            override fun recent(count: Int) = emptyList<AuditEntry>()
            override fun byWarp(warpId: UUID, count: Int) = emptyList<AuditEntry>()
            override fun byPlayer(playerId: UUID, count: Int) = emptyList<AuditEntry>()
            override fun byWarpPrefix(idPrefix: String, count: Int) = emptyList<AuditEntry>()
        }
        val tolerant = InactiveWarpCleanup(repo, coOwners, discoveries, delete, refund, effects, effects, failing,
            isOnline = { false }, clock = { now })
        val outcome = tolerant.apply(tolerant.find(tolerant.snapshot(), 30) { daysAgo(90) }, InactiveAction.GLOBAL, 30)
        assertEquals(1, outcome.madeGlobal)
        assertEquals(1, outcome.skipped)
    }

    @Test
    fun nothingIsFoundWhenSomeoneWasSeenWithinTheLimit() {
        addWarp()
        assertTrue(found(limit = 30, away = 10).isEmpty())
    }

    // exempt owners and the removal cap

    @Test
    fun anExemptOwnersWaystoneIsNeverListedOrTouched() {
        val spared = addWarp(by = helper)
        val other = addWarp()
        exempt += helper
        assertEquals(listOf(other.id), found().map { it.warp.id })
        // Even a list made before the exemption is respected when it is applied
        val outcome = cleanup.apply(cleanup.find(cleanup.snapshot(), 30) { daysAgo(90) } + InactiveWarps.Inactive(spared, daysAgo(90)),
            InactiveAction.REMOVE, 30)
        assertEquals(1, outcome.removed)
        assertNotNull(repo.getById(spared.id))
        assertNull(repo.getById(other.id))
    }

    @Test
    fun removeStopsAtTheCapAndLeavesTheRestForTheNextRun() {
        val warps = List(5) { addWarp() }
        cap = 2
        val first = cleanup.apply(found(), InactiveAction.REMOVE, 30)
        assertEquals(2, first.removed)
        assertEquals(3, first.skipped)
        assertEquals(3, warps.count { repo.getById(it.id) != null })
        val second = cleanup.apply(found(), InactiveAction.REMOVE, 30)
        assertEquals(2, second.removed)
        assertEquals(1, warps.count { repo.getById(it.id) != null })
    }

    @Test
    fun zeroMeansNoCapAndTheCapDoesNotLimitFlagOrGlobal() {
        List(4) { addWarp() }
        assertEquals(4, cleanup.apply(found(), InactiveAction.REMOVE, 30).removed)
        List(3) { addWarp() }
        cap = 1
        assertEquals(3, cleanup.apply(found(), InactiveAction.GLOBAL, 30).madeGlobal)
    }
}
