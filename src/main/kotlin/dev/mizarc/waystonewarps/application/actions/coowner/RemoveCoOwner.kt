package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/**
 * Takes co-owner rights away again. Only the owner (or an admin with the bypass permission) can do this.
 */
class RemoveCoOwner(
    private val coOwnerRepository: CoOwnerRepository,
    private val warpRepository: WarpRepository,
    private val discoveryNotificationRepository: DiscoveryNotificationRepository,
    private val audit: AuditLog? = null
) {
    fun execute(
        editorPlayerId: UUID,
        warpId: UUID,
        targetPlayerId: UUID,
        bypassOwnership: Boolean = false
    ): CoOwnerResult {
        val warp = warpRepository.getById(warpId) ?: return CoOwnerResult.WARP_NOT_FOUND
        if (!bypassOwnership && warp.playerId != editorPlayerId) return CoOwnerResult.NOT_AUTHORIZED
        if (!coOwnerRepository.isCoOwner(warpId, targetPlayerId)) return CoOwnerResult.NOT_CO_OWNER

        coOwnerRepository.revoke(warpId, targetPlayerId)
        // Only owners and co-owners can have discovery notifications, so the setting goes with the role
        discoveryNotificationRepository.setEnabled(warpId, targetPlayerId, false)
        audit?.record(AuditAction.COOWNER_REMOVE, warp, editorPlayerId, "co-owner $targetPlayerId")
        return CoOwnerResult.SUCCESS
    }
}
