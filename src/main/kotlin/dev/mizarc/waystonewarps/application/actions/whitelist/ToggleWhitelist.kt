package dev.mizarc.waystonewarps.application.actions.whitelist

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.util.UUID

class ToggleWhitelist(
    private val whitelistRepository: WhitelistRepository,
    private val warpRepository: WarpRepository,
    private val coOwnerRepository: CoOwnerRepository
) {

    fun execute(
        editorPlayerId: UUID,
        warpId: UUID,
        targetPlayerId: UUID,
        bypassOwnership: Boolean = false,
    ): Result<Boolean> {
        val warp = warpRepository.getById(warpId) ?: return Result.failure(Exception("Warp not found"))

        // Check if the editor owns or co-owns the warp
        if (warp.playerId != editorPlayerId && !bypassOwnership && !coOwnerRepository.hasPermission(warpId, editorPlayerId, CoOwnerPermission.PLAYERS)) {
            return Result.failure(Exception("Not authorized"))
        }

        // Co-owners always have access, so there is nothing to toggle
        if (coOwnerRepository.isCoOwner(warpId, targetPlayerId)) {
            return Result.failure(Exception("Co-owners always have access"))
        }

        val result = if (whitelistRepository.isWhitelisted(warpId, targetPlayerId)) {
            whitelistRepository.remove(warpId, targetPlayerId)
            false
        } else {
            whitelistRepository.add(Whitelist(warpId, targetPlayerId))
            true
        }

        return Result.success(result)
    }
}