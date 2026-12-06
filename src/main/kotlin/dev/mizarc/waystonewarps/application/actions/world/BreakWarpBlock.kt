package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.results.BreakWarpResult
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.util.UUID

class BreakWarpBlock(
    private val warpRepository: WarpRepository,
    private val structureBuilderService: StructureBuilderService,
    private val discoveryRepository: DiscoveryRepository,
    private val whitelistRepository: WhitelistRepository,
    private val structureParticleService: StructureParticleService,
    private val hologramService: HologramService,
    private val warpEventPublisher: WarpEventPublisher,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoveryNotificationRepository: DiscoveryNotificationRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val audit: AuditLog? = null,
    private val archive: WarpArchive? = null
) {
    /** [actorId] is the player who broke it, for the audit log. */
    fun execute(position: Position3D, worldId: UUID, actorId: UUID? = null): BreakWarpResult  {
        val warp = warpRepository.getByPosition(position, worldId) ?: return BreakWarpResult.WarpNotFound

        // Count the hit. The count starts over if the first hit was more than ten seconds ago
        val hitsLeft = warp.registerBreakHit(clock())

        // Warp still needs more breaks to fully break
        if (hitsLeft > 0) {
            return BreakWarpResult.Breaking(hitsLeft)
        }

        // Warp has been broken. With soft-delete on it is kept in the trash first, before its lists are cleared
        archive?.archive(warp, actorId, DeleteReason.PLAYER_BREAK)
        warpRepository.remove(warp.id)
        
        // Remove all discoveries for this warp
        discoveryRepository.getByWarp(warp.id).forEach { discovery ->
            discoveryRepository.remove(discovery.warpId, discovery.playerId)
        }
        
        // Remove all whitelist entries for this warp
        whitelistRepository.removeByWarp(warp.id)

        // Remove all co-owners and discovery notification settings for this warp
        coOwnerRepository.revokeAll(warp.id)
        discoveryNotificationRepository.clearWarp(warp.id)
        
        structureBuilderService.revertStructure(warp)
        structureParticleService.removeParticles(warp)
        hologramService.removeHologram(warp)
        warpEventPublisher.warpDeleted(warp)
        audit?.record(AuditAction.BREAK, warp, actorId)
        return BreakWarpResult.Success(warp)
    }
}