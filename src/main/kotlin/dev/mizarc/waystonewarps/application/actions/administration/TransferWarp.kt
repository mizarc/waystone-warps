package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.time.Instant
import java.util.UUID

/**
 * Gives a waystone to another player (an admin action; there is no player command for it).
 *
 * Decisions, so they are not redone:
 * - `paidCost` is cleared. It is what the previous owner paid for the waystone beyond their free limit, and it is
 *   what a refund hands back to the owner when the waystone is removed. The new owner paid nothing, so keeping it
 *   would let a transfer turn into a way to move a refund to someone else. The previous owner gets no refund.
 * - `skinPaidCost` is kept. It records its own payer, and a later skin change refunds that payer.
 * - Everything else stays: name, skin, icon, lock, group, whitelist, co-owners, discoveries and the position.
 *   A co-owner entry of the new owner is removed, as they own it now.
 * - The new owner is made to have discovered it, so it is in their lists.
 * - A new owner who already has a waystone with the same name blocks the transfer. Limits are not checked.
 */
class TransferWarp(
    private val warpRepository: WarpRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val warpEventPublisher: WarpEventPublisher,
    private val audit: AuditLog? = null
) {
    /** [actorId] is the admin who did it, for the audit log. */
    fun execute(warpId: UUID, newOwnerId: UUID, actorId: UUID? = null): TransferWarpResult {
        val warp = warpRepository.getById(warpId) ?: return TransferWarpResult.WarpNotFound
        if (warp.playerId == newOwnerId) return TransferWarpResult.SameOwner
        if (warpRepository.getByName(newOwnerId, warp.name) != null) return TransferWarpResult.NameTaken

        val oldWarp = warp.copy()
        val previousOwnerId = warp.playerId
        warp.playerId = newOwnerId
        warp.paidCost = null
        coOwnerRepository.revoke(warp.id, newOwnerId)
        if (discoveryRepository.getByWarpAndPlayer(warp.id, newOwnerId) == null) {
            discoveryRepository.add(Discovery(warp.id, newOwnerId, Instant.now()))
        }
        warpRepository.update(warp)
        warpEventPublisher.warpModified(oldWarp, warp)
        audit?.record(AuditAction.TRANSFER, warp, actorId, "previous owner $previousOwnerId")
        return TransferWarpResult.Success(warp, previousOwnerId)
    }
}
