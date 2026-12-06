package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/**
 * Appoints a co-owner. Only the owner (or an admin with the bypass permission) can do this, and the player
 * must already have discovered the waystone, so nobody can be added without having made the trip first.
 */
class AddCoOwner(
    private val coOwnerRepository: CoOwnerRepository,
    private val warpRepository: WarpRepository,
    private val discoveryRepository: DiscoveryRepository,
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

        return when {
            targetPlayerId == warp.playerId -> CoOwnerResult.TARGET_IS_OWNER
            coOwnerRepository.isCoOwner(warpId, targetPlayerId) -> CoOwnerResult.ALREADY_CO_OWNER
            discoveryRepository.getByWarpAndPlayer(warpId, targetPlayerId) == null -> CoOwnerResult.NOT_DISCOVERED
            else -> {
                coOwnerRepository.grant(warpId, targetPlayerId)
                audit?.record(AuditAction.COOWNER_ADD, warp, editorPlayerId, "co-owner $targetPlayerId")
                CoOwnerResult.SUCCESS
            }
        }
    }
}
