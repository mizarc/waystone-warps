package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.time.Instant
import java.util.Collections
import java.util.UUID

/**
 * The inactive-owner cleanup, in two halves so the slow part can run off the main thread: [snapshot] reads the
 * repositories (global thread), the caller looks up when the people were last seen (any thread), then [find] and
 * [apply] run on the global thread again. Nothing here knows about threads or Bukkit.
 */
class InactiveWarpCleanup(
    private val warpRepository: WarpRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val deleteWarp: DeleteWarp,
    private val refundExtraWarpCost: RefundExtraWarpCost,
    private val hologramService: HologramService,
    private val warpEventPublisher: WarpEventPublisher,
    private val audit: AuditLog? = null,
    /** Whether a player is on the server right now; someone who is back is never touched. */
    private val isOnline: (UUID) -> Boolean = { false },
    /** Owners whose waystones are never touched (`inactive_owner_exempt`), read on every call so a reload counts. */
    private val exempt: () -> Set<UUID> = { emptySet() },
    /** The most waystones a REMOVE run deletes; 0 = no limit. The rest wait for the next run. */
    private val maxRemovals: () -> Int = { 0 },
    private val clock: () -> Instant = Instant::now
) {
    /** What one [apply] did. [flagged] is every waystone found in FLAG mode, [newlyFlagged] those logged this time. */
    data class Outcome(
        val flagged: Int = 0, val newlyFlagged: Int = 0, val madeGlobal: Int = 0, val removed: Int = 0, val skipped: Int = 0
    )

    // Waystones already flagged in the audit log since the server started, so a six-hourly check logs each only once
    private val flaggedBefore: MutableSet<UUID> = Collections.synchronizedSet(HashSet())

    /** Every waystone with its people and last waystone activity, copied so it can be used on another thread. */
    fun snapshot(): List<InactiveWarps.Entry> = warpRepository.getAll().map { warp ->
        val people = HashSet<UUID>()
        people += warp.playerId
        people += coOwnerRepository.coOwnersOf(warp.id)
        var latest = warp.creationTime
        for (discovery in discoveryRepository.getByWarp(warp.id)) {
            if (discovery.lastVisitedTime.isAfter(latest)) latest = discovery.lastVisitedTime
            if (discovery.discoveredTime.isAfter(latest)) latest = discovery.discoveredTime
        }
        // A copy, so a later change to the live waystone (new owner) can be told apart in apply()
        InactiveWarps.Entry(warp.copy(), people, latest)
    }

    /** The inactive waystones among [entries] ([InactiveWarps.find] with this action's clock). */
    fun find(entries: List<InactiveWarps.Entry>, days: Int, lastSeen: (UUID) -> Instant?): List<InactiveWarps.Inactive> =
        exempt().let { skip -> InactiveWarps.find(entries, clock(), days, lastSeen).filter { it.warp.playerId !in skip } }

    /**
     * Does [action] to each of [found]. A waystone that has changed since the snapshot (gone, given to someone
     * else) or whose owner or co-owner is online again is skipped, and one that fails never stops the others.
     */
    fun apply(found: List<InactiveWarps.Inactive>, action: InactiveAction, days: Int): Outcome {
        var newlyFlagged = 0
        var madeGlobal = 0
        var removed = 0
        var skipped = 0
        val stillInactive = HashSet<UUID>()
        val skipOwners = exempt()
        val cap = maxRemovals()
        for (item in found) {
            try {
                val warp = warpRepository.getById(item.warp.id)
                if (warp == null || warp.playerId != item.warp.playerId) {
                    skipped++
                    continue
                }
                if (warp.playerId in skipOwners) {
                    skipped++
                    continue
                }
                val someoneBack = isOnline(warp.playerId) || coOwnerRepository.coOwnersOf(warp.id).any(isOnline)
                if (someoneBack) {
                    skipped++
                    continue
                }
                val quiet = "no activity for ${InactiveWarps.daysAgo(item.lastActivity, clock())} days (limit $days)"
                when (action) {
                    InactiveAction.FLAG -> {
                        stillInactive += warp.id
                        if (flaggedBefore.add(warp.id)) {
                            newlyFlagged++
                            audit?.record(AuditAction.INACTIVE_FLAG, warp, null, quiet)
                        }
                    }
                    InactiveAction.GLOBAL -> {
                        if (warp.accessLevel == WarpAccess.GLOBAL) continue
                        val old = warp.copy()
                        warp.accessLevel = WarpAccess.GLOBAL
                        warpRepository.update(warp)
                        hologramService.updateHologram(warp)
                        warpEventPublisher.warpModified(old, warp)
                        audit?.record(AuditAction.INACTIVE_GLOBAL, warp, null, "${old.accessLevel} -> GLOBAL, $quiet")
                        madeGlobal++
                    }
                    InactiveAction.REMOVE -> {
                        if (cap > 0 && removed >= cap) {
                            // Over the limit for this run: it stays inactive and is looked at again next time
                            skipped++
                            continue
                        }
                        val gone = deleteWarp.execute(warp.id, null, DeleteReason.INACTIVE)
                        if (gone == null) {
                            skipped++
                        } else {
                            // The owner is offline, so this queues the refund for their next join
                            refundExtraWarpCost.execute(gone.playerId, gone)
                            removed++
                        }
                    }
                }
            } catch (e: Exception) {
                skipped++
            }
        }
        // A waystone that is not inactive any more is logged again if it falls inactive later
        flaggedBefore.retainAll(stillInactive)
        val flagged = if (action == InactiveAction.FLAG) stillInactive.size else 0
        return Outcome(flagged, newlyFlagged, madeGlobal, removed, skipped)
    }
}
