package dev.mizarc.waystonewarps.application.actions.world

import IconMeta
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.time.Instant
import java.util.*

/**
 * This action handles the validation and business logic for the creation
 * of warps.
 *
 * @property warpRepository Repository for accessing warp data.
 * @property playerAttributeService Service for accessing player attributes.
 */
class CreateWarp(private val warpRepository: WarpRepository,
                 private val playerAttributeService: PlayerAttributeService,
                 private val structureBuilderService: StructureBuilderService,
                 private val discoveryRepository: DiscoveryRepository,
                 private val structureParticleService: StructureParticleService,
                 private val hologramService: HologramService,
                 private val warpEventPublisher: WarpEventPublisher,
                 private val defaultIcon: () -> String
) {

    /**
     * Executes the warp creation action.
     *
     * This method checks the provided name for validity, ensures the player
     * does not exceed their warp limit, and creates the warp if all conditions
     * are met.
     *
     * @param playerId The ID of the player creating the warp.
     * @param name The name of the warp to be created.
     * @param icon The material name for the warp's icon, or null for the default icon.
     * @return A `CreateWarpResult` indicating the outcome of the operation.
     */
    fun execute(playerId: UUID, name: String, position3D: Position3D, worldId: UUID,
                baseBlock: String, icon: String? = null, iconMeta: IconMeta = IconMeta()): CreateWarpResult {
        val warps = warpRepository.getByPlayer(playerId)
        val warpLimit = playerAttributeService.getWarpLimit(playerId)

        // Check if player has unlimited warps or hasn't reached their limit
        if (warpLimit != Int.MAX_VALUE && warps.count() >= warpLimit) {
            return CreateWarpResult.LimitExceeded
        }

        // Players type colour codes with an ampersand, the stored name uses the real codes
        val warpName = WarpNames.fromTyped(name)
        if (WarpNames.plain(warpName).isBlank()) {
            return CreateWarpResult.NameCannotBeBlank
        }

        val existingWarp = warpRepository.getByName(playerId, warpName)
        if (existingWarp != null) {
            return CreateWarpResult.NameAlreadyExists
        }

        val newWarp = Warp(worldId, playerId, position3D, warpName, baseBlock)
        newWarp.icon = icon ?: defaultIcon()
        newWarp.iconMeta = iconMeta
        val discovery = Discovery(newWarp.id, playerId, Instant.now())
        warpRepository.add(newWarp)
        discoveryRepository.add(discovery)
        structureBuilderService.spawnStructure(newWarp)
        structureParticleService.spawnParticles(newWarp)
        hologramService.spawnHologram(newWarp)
        warpEventPublisher.warpCreated(newWarp)
        return CreateWarpResult.Success(newWarp)
    }
}
