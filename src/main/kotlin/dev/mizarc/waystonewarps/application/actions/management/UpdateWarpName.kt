package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.results.UpdateWarpNameResult
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.*

class UpdateWarpName(
    private val warpRepository: WarpRepository, 
    private val hologramService: HologramService,
    private val warpEventPublisher: WarpEventPublisher,
    private val coOwnerRepository: CoOwnerRepository,
    private val audit: AuditLog? = null
) {
    fun execute(
        warpId: UUID,
        editorPlayerId: UUID,
        name: String,
        bypassOwnership: Boolean = false,
    ): UpdateWarpNameResult {
        // Players type colour codes with an ampersand, the stored name uses the real codes
        val newName = WarpNames.fromTyped(name)
        if (WarpNames.plain(newName).isBlank()) return UpdateWarpNameResult.NAME_BLANK

        val warp = warpRepository.getById(warpId) ?: return UpdateWarpNameResult.WARP_NOT_FOUND

        // Check if the editor owns or co-owns the warp
        if (warp.playerId != editorPlayerId && !bypassOwnership && !coOwnerRepository.hasPermission(warpId, editorPlayerId, CoOwnerPermission.RENAME)) {
            return UpdateWarpNameResult.NOT_AUTHORIZED
        }

        // Use the warp owner's ID to check for duplicate names
        if (warpRepository.getByName(warp.playerId, newName) != null) {
             return UpdateWarpNameResult.NAME_ALREADY_TAKEN
        }

        val oldWarp = warp.copy()
        warp.name = newName
        warpRepository.update(warp)
        hologramService.updateHologram(warp)
        warpEventPublisher.warpModified(oldWarp, warp)
        audit?.record(AuditAction.RENAME, warp, editorPlayerId, "${WarpNames.plain(oldWarp.name)} -> ${WarpNames.plain(warp.name)}")
        return UpdateWarpNameResult.SUCCESS
    }
}