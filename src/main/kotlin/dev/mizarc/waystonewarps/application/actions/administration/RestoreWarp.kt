package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpGroupRepository
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.domain.world.WorldService
import java.time.Instant
import java.util.UUID

/**
 * Puts a deleted waystone back (an admin action). Decisions, so they are not redone:
 * - It needs a loaded world and a free position. Otherwise nothing changes and the entry stays in the trash.
 * - `paidCost` is cleared: the refund was already paid when it was deleted, so breaking it again must not pay twice.
 *   `skinPaidCost` is kept (it records its own payer).
 * - A name the owner has since used for another waystone gets " (restored)", then " (restored 2)" and so on.
 * - A group that no longer exists is dropped. Co-owners (with their permissions), the whitelist and the discoveries
 *   come back as they were; the owner is made to have discovered it.
 * - If anything fails, what was done is undone and the entry stays in the trash.
 */
class RestoreWarp(
    private val deletedRepository: DeletedWarpRepository,
    private val warpRepository: WarpRepository,
    private val worldService: WorldService,
    private val coOwnerRepository: CoOwnerRepository,
    private val whitelistRepository: WhitelistRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val warpGroupRepository: WarpGroupRepository,
    private val structureBuilderService: StructureBuilderService,
    private val structureParticleService: StructureParticleService,
    private val hologramService: HologramService,
    private val warpEventPublisher: WarpEventPublisher,
    private val audit: AuditLog? = null,
    private val clock: () -> Instant = Instant::now
) {
    /**
     * Like [execute], but first looks at the block where the waystone goes (on the thread that owns it, which Folia
     * needs) and refuses with [RestoreWarpResult.SpotOccupied] when something other than air or a lodestone stands
     * there, because the structure would overwrite it. [force] skips that look. [whenDone] gets the result, maybe on
     * another thread than the caller's.
     */
    fun executeChecked(id: UUID, actorId: UUID?, force: Boolean, whenDone: (RestoreWarpResult) -> Unit) {
        val entry = deletedRepository.getById(id)
        if (entry == null) {
            whenDone(RestoreWarpResult.NotFound)
            return
        }
        val old = entry.warp
        if (force || worldService.isWorldInvalid(old.worldId)) {
            whenDone(execute(id, actorId))
            return
        }
        try {
            structureBuilderService.inspectSpot(old) { blocking ->
                whenDone(if (blocking != null) RestoreWarpResult.SpotOccupied(blocking) else execute(id, actorId))
            }
        } catch (e: Exception) {
            whenDone(RestoreWarpResult.Failed)
        }
    }

    /** [actorId] is the admin, for the audit log. */
    fun execute(id: UUID, actorId: UUID? = null): RestoreWarpResult {
        val entry = deletedRepository.getById(id) ?: return RestoreWarpResult.NotFound
        val old = entry.warp
        if (worldService.isWorldInvalid(old.worldId)) return RestoreWarpResult.WorldMissing
        (warpRepository.getByPosition(old.position, old.worldId) ?: warpRepository.getById(old.id))
            ?.let { return RestoreWarpResult.PositionTaken(it) }

        val warp = old.copy()
        warp.paidCost = null
        val name = freeName(warp.playerId, warp.name)
        val renamed = name != warp.name
        warp.name = name
        warp.groupId = warp.groupId?.takeIf { warpGroupRepository.getById(it) != null }

        try {
            warpRepository.add(warp)
            for (coOwner in entry.coOwners) {
                coOwnerRepository.grant(warp.id, coOwner.playerId)
                coOwnerRepository.setPermissions(warp.id, coOwner.playerId, coOwner.permissions)
            }
            for (player in entry.whitelist) whitelistRepository.add(Whitelist(warp.id, player))
            for (discovery in entry.discoveries) {
                discoveryRepository.add(Discovery(warp.id, discovery.playerId, discovery.discoveredTime,
                    discovery.lastVisitedTime, discovery.isFavourite))
            }
            if (discoveryRepository.getByWarpAndPlayer(warp.id, warp.playerId) == null) {
                discoveryRepository.add(Discovery(warp.id, warp.playerId, clock()))
            }
            structureBuilderService.spawnStructure(warp)
            structureParticleService.spawnParticles(warp)
            hologramService.spawnHologram(warp)
        } catch (e: Exception) {
            undo(warp)
            return RestoreWarpResult.Failed
        }

        deletedRepository.remove(id)
        warpEventPublisher.warpCreated(warp)
        val reason = "deleted ${entry.reason.name} ${entry.deletedAt}" + if (renamed) ", renamed from ${WarpNames.plain(old.name)}" else ""
        audit?.record(AuditAction.RESTORE, warp, actorId, reason)
        return RestoreWarpResult.Success(warp, renamed)
    }

    /** [name], or the first of "name (restored)", "name (restored 2)", ... that the owner has not used. */
    private fun freeName(ownerId: UUID, name: String): String {
        if (warpRepository.getByName(ownerId, name) == null) return name
        var candidate = "$name (restored)"
        var number = 2
        while (warpRepository.getByName(ownerId, candidate) != null) {
            candidate = "$name (restored $number)"
            number++
        }
        return candidate
    }

    /** Takes back everything a failed restore did. Every step is tried even if an earlier one fails. */
    private fun undo(warp: Warp) {
        val steps = listOf<() -> Unit>(
            { structureBuilderService.revertStructure(warp) },
            { structureParticleService.removeParticles(warp) },
            { hologramService.removeHologram(warp) },
            { discoveryRepository.getByWarp(warp.id).forEach { discoveryRepository.remove(it.warpId, it.playerId) } },
            { whitelistRepository.removeByWarp(warp.id) },
            { coOwnerRepository.revokeAll(warp.id) },
            { warpRepository.remove(warp.id) }
        )
        steps.forEach { runCatching(it) }
    }
}
