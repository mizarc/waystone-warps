package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.results.OwnerTransferResult
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/**
 * An owner gives their own waystone to a co-owner or to a player who discovered it (`owner_transfer`). The change
 * itself is [TransferWarp] (same rules as the admin command: `paidCost` cleared, name clash refused, limits not
 * checked), with the old owner as the actor in the audit log. Admins keep `/ww waystones transfer`.
 */
class OwnerTransferWarp(
    private val warpRepository: WarpRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val transferWarp: TransferWarp,
    /** `owner_transfer`. Pass it by name: it is a lambda. */
    private val enabled: () -> Boolean = { true }
) {
    fun execute(ownerId: UUID, warpId: UUID, newOwnerId: UUID): OwnerTransferResult {
        if (!enabled()) return OwnerTransferResult.Disabled
        val warp = warpRepository.getById(warpId) ?: return OwnerTransferResult.WarpNotFound
        if (warp.playerId != ownerId) return OwnerTransferResult.NotOwner
        if (newOwnerId == ownerId) return OwnerTransferResult.SameOwner
        val eligible = coOwnerRepository.isCoOwner(warpId, newOwnerId) ||
            discoveryRepository.getByWarpAndPlayer(warpId, newOwnerId) != null
        if (!eligible) return OwnerTransferResult.NotEligible

        return when (val result = transferWarp.execute(warpId, newOwnerId, actorId = ownerId)) {
            is TransferWarpResult.Success -> OwnerTransferResult.Success(result.warp, result.previousOwnerId)
            TransferWarpResult.WarpNotFound -> OwnerTransferResult.WarpNotFound
            TransferWarpResult.SameOwner -> OwnerTransferResult.SameOwner
            TransferWarpResult.NameTaken -> OwnerTransferResult.NameTaken
        }
    }

    /** Who the owner can pick: co-owners and players who discovered it, never the owner. Order is not defined. */
    fun candidates(warpId: UUID): Set<UUID> {
        val warp = warpRepository.getById(warpId) ?: return emptySet()
        val ids = discoveryRepository.getByWarp(warpId).map { it.playerId }.toMutableSet()
        ids += coOwnerRepository.coOwnersOf(warpId)
        ids.remove(warp.playerId)
        return ids
    }
}
