package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.util.UUID

/**
 * Removes a waystone straight away, the way breaking it does but without the three hits (an admin action). The
 * structure goes back to a plain lodestone and base block. Refunding the owner is up to the caller.
 */
class DeleteWarp(
    private val warpRepository: WarpRepository,
    private val structureBuilderService: StructureBuilderService,
    private val discoveryRepository: DiscoveryRepository,
    private val whitelistRepository: WhitelistRepository,
    private val structureParticleService: StructureParticleService,
    private val hologramService: HologramService,
    private val warpEventPublisher: WarpEventPublisher,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoveryNotificationRepository: DiscoveryNotificationRepository,
    private val audit: AuditLog? = null,
    private val archive: WarpArchive? = null
) {
    /**
     * Returns the removed waystone, or null if there was none with this id. [actorId] is the admin, for the audit log
     * and the trash. With soft-delete on, the waystone is kept in the trash first (before its co-owners, whitelist and
     * discoveries are cleared); [reason] says why (`INACTIVE` is the inactive-owner cleanup).
     */
    fun execute(warpId: UUID, actorId: UUID? = null, reason: DeleteReason = DeleteReason.ADMIN_DELETE): Warp? {
        val warp = warpRepository.getById(warpId) ?: return null

        archive?.archive(warp, actorId, reason)

        warpRepository.remove(warp.id)
        discoveryRepository.getByWarp(warp.id).forEach { discoveryRepository.remove(it.warpId, it.playerId) }
        whitelistRepository.removeByWarp(warp.id)
        coOwnerRepository.revokeAll(warp.id)
        discoveryNotificationRepository.clearWarp(warp.id)

        structureBuilderService.revertStructure(warp)
        structureParticleService.removeParticles(warp)
        hologramService.removeHologram(warp)
        warpEventPublisher.warpDeleted(warp)
        audit?.record(
            if (reason == DeleteReason.INACTIVE) AuditAction.INACTIVE_REMOVE else AuditAction.ADMIN_DELETE, warp, actorId
        )
        return warp
    }
}
