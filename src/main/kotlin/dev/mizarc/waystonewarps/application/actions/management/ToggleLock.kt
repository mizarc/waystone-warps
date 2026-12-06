package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

class ToggleLock(private val warpRepository: WarpRepository,
                 private val warpEventPublisher: WarpEventPublisher,
                 private val coOwnerRepository: CoOwnerRepository,
                 private val hologramService: HologramService? = null,
                 private val audit: AuditLog? = null) {
    fun execute(playerId: UUID, warpId: UUID, bypassOwnership: Boolean = false, canSetServer: Boolean = false): Result<Unit> {
        val warp = warpRepository.getById(warpId) ?: return Result.failure(Exception("Warp not found"))

        // Check if the player owns or co-owns the warp
        if (warp.playerId != playerId && !bypassOwnership && !coOwnerRepository.hasPermission(warpId, playerId, CoOwnerPermission.ACCESS)) {
            return Result.failure(Exception("Not authorized"))
        }

        // Only server admins can change a GLOBAL warp
        if (warp.accessLevel == WarpAccess.GLOBAL && !canSetServer) {
            return Result.failure(Exception("Insufficient permissions to change a global warp"))
        }

        val oldWarp = warp.copy()
        warp.accessLevel = when (warp.accessLevel) {
            WarpAccess.PUBLIC -> WarpAccess.PRIVATE
            WarpAccess.PRIVATE -> if (canSetServer) WarpAccess.GLOBAL else WarpAccess.PUBLIC
            WarpAccess.GLOBAL -> WarpAccess.PUBLIC
        }
        warpRepository.update(warp)
        // The hologram shows the coordinates only while the waystone is not private
        hologramService?.updateHologram(warp)
        warpEventPublisher.warpModified(oldWarp, warp)
        audit?.record(AuditAction.ACCESS, warp, playerId, "${oldWarp.accessLevel} -> ${warp.accessLevel}")
        return Result.success(Unit)
    }
}