package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/**
 * Chooses what a co-owner may do. Only the owner (or an admin with the bypass permission) can do this, and only for
 * someone who already is a co-owner.
 */
class SetCoOwnerPermission(
    private val coOwnerRepository: CoOwnerRepository,
    private val warpRepository: WarpRepository
) {
    /** Replaces everything the co-owner may do with [permissions]. */
    fun execute(
        editorPlayerId: UUID,
        warpId: UUID,
        targetPlayerId: UUID,
        permissions: CoOwnerPermissions,
        bypassOwnership: Boolean = false
    ): CoOwnerResult {
        val warp = warpRepository.getById(warpId) ?: return CoOwnerResult.WARP_NOT_FOUND
        if (!bypassOwnership && warp.playerId != editorPlayerId) return CoOwnerResult.NOT_AUTHORIZED
        if (!coOwnerRepository.isCoOwner(warpId, targetPlayerId)) return CoOwnerResult.NOT_CO_OWNER

        coOwnerRepository.setPermissions(warpId, targetPlayerId, permissions)
        return CoOwnerResult.SUCCESS
    }

    /** Turns one permission on if it is off and off if it is on, leaving the others as they are. */
    fun toggle(
        editorPlayerId: UUID,
        warpId: UUID,
        targetPlayerId: UUID,
        permission: CoOwnerPermission,
        bypassOwnership: Boolean = false
    ): CoOwnerResult {
        val warp = warpRepository.getById(warpId) ?: return CoOwnerResult.WARP_NOT_FOUND
        if (!bypassOwnership && warp.playerId != editorPlayerId) return CoOwnerResult.NOT_AUTHORIZED
        if (!coOwnerRepository.isCoOwner(warpId, targetPlayerId)) return CoOwnerResult.NOT_CO_OWNER

        val current = coOwnerRepository.permissionsOf(warpId, targetPlayerId)
        coOwnerRepository.setPermissions(warpId, targetPlayerId, current.toggled(permission))
        return CoOwnerResult.SUCCESS
    }
}
