package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

class AddAllDisplays(private val warpRepository: WarpRepository,
                         private val structureBuilderService: StructureBuilderService,
                         private val hologramService: HologramService) {
    /** Sets up the structures and holograms of every waystone, or only those in [worldId] when it is given. */
    fun execute(worldId: UUID? = null) {
        val warps = if (worldId == null) warpRepository.getAll() else warpRepository.getByWorld(worldId)
        for (warp in warps) {
            structureBuilderService.spawnStructure(warp)
            hologramService.spawnHologram(warp)
        }
    }
}
