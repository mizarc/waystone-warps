package dev.mizarc.waystonewarps.application.lifecycle

import IconMeta
import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDeletedWarps
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestPendingRefunds
import dev.mizarc.waystonewarps.application.TestWarpGroups
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.TestWorlds
import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.InactiveWarpCleanup
import dev.mizarc.waystonewarps.application.actions.administration.RemoveAllInvalidWarps
import dev.mizarc.waystonewarps.application.actions.administration.RestoreWarp
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.world.BreakWarpBlock
import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every lifecycle action wired to the fakes with one injected clock (`now`), for the S4 tests. */
class LifeWorld(var days: Int = -1) {
    val admin: UUID = UUID.randomUUID()
    val home: UUID = UUID.randomUUID()
    val far: UUID = UUID.randomUUID()
    var now: Instant = Instant.parse("2026-06-01T00:00:00Z")
    val old: Instant = Instant.parse("2020-01-01T00:00:00Z")
    val repo = TestWarpRepository()
    val discoveries = TestDiscoveries()
    val whitelists = TestWhitelists()
    val coOwners = TestCoOwners()
    val notifications = TestNotifications()
    val effects = TestWorldEffects()
    val audit = TestAuditLog()
    val trash = TestDeletedWarps()
    val groups = TestWarpGroups()
    val worlds = TestWorlds()
    val payments = TestPayments()
    val pending = TestPendingRefunds()
    val restoredIds = HashSet<UUID>()

    val archive = WarpArchive(trash, coOwners, whitelists, discoveries, { days }, { now })
    val delete = DeleteWarp(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, audit, archive)
    val breaker = BreakWarpBlock(
        repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications,
        clock = { now.toEpochMilli() }, audit = audit, archive = archive
    )
    val restore = RestoreWarp(
        trash, repo, worlds, coOwners, whitelists, discoveries, groups, effects, effects, effects, effects, audit,
        clock = { now }
    )
    val transfer = TransferWarp(repo, coOwners, discoveries, effects, audit)
    val removeInvalid = RemoveAllInvalidWarps(repo, worlds, discoveries, whitelists, coOwners, notifications, effects, audit)
    val cleanup = InactiveWarpCleanup(
        repo, coOwners, discoveries, delete, RefundExtraWarpCost(payments, TestConfig(), pending), effects, effects, audit,
        clock = { now }
    )

    /** A live waystone with its owner's discovery, as the plugin leaves it after placing one. */
    fun add(
        owner: UUID, name: String, x: Int, paid: String? = null, skinPaid: String? = null,
        created: Instant = now, world: UUID = home
    ): Warp {
        val warp = Warp(
            UUID.randomUUID(), owner, created, name, world, Position3D(x, 64, 0), "LODESTONE", IconMeta(), "STONE",
            WarpAccess.PUBLIC, null, paid, skinPaid
        )
        repo.add(warp)
        discoveries.add(Discovery(warp.id, owner, created))
        return warp
    }

    /** Three hits at the same instant, the way a player breaks it. */
    fun breakIt(warp: Warp) {
        repeat(3) { breaker.execute(warp.position, warp.worldId, admin) }
    }

    fun restoreNoted(id: UUID): RestoreWarpResult {
        val result = restore.execute(id, admin)
        if (result is RestoreWarpResult.Success) restoredIds += result.warp.id
        return result
    }

    /** Runs the inactive-owner cleanup in REMOVE mode; every last-seen date is far in the past. */
    fun inactiveRemove(limitDays: Int = 30): InactiveWarpCleanup.Outcome {
        val found = cleanup.find(cleanup.snapshot(), limitDays) { old }
        return cleanup.apply(found, InactiveAction.REMOVE, limitDays)
    }

    /** The rules that must hold after every operation. [context] goes into the failure message (seed, steps). */
    fun assertInvariants(context: String) {
        val live = repo.warps.keys
        assertTrue(live.intersect(trash.entries.keys).isEmpty(), "an id is live and trashed at once: $context")
        assertTrue(discoveries.discoveries.all { it.warpId in live }, "discovery of a gone waystone: $context")
        assertTrue(whitelists.entries.all { it.first in live }, "whitelist row of a gone waystone: $context")
        assertTrue(coOwners.granted.all { it.first in live }, "co-owner row of a gone waystone: $context")
        for ((key, same) in repo.warps.values.groupBy { it.playerId to it.name }) {
            assertEquals(1, same.size, "owner has two waystones named ${key.second}: $context")
        }
        assertTrue(repo.warps.values.none { it.id in restoredIds && it.paidCost != null }, "restored paidCost not cleared: $context")
    }
}
