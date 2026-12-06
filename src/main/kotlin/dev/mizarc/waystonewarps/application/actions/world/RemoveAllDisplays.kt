package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.domain.warps.WarpRepository

class RemoveAllDisplays(private val warpRepository: WarpRepository,
                         private val structureBuilderService: StructureBuilderService,
                         private val hologramService: HologramService) {
    /**
     * Takes down the displays of every waystone whose chunk is loaded. The others are left as they are, because
     * reaching them would load their chunks just to shut down; they are put right when their chunks load again.
     */
    fun execute() {
        val warps = warpRepository.getAll()
        for (warp in warps) {
            if (!structureBuilderService.isLoaded(warp)) continue
            structureBuilderService.revertStructure(warp)
            hologramService.removeHologram(warp)
        }
    }
}
