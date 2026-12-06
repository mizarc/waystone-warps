package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

class AddAllDisplays(private val warpRepository: WarpRepository,
                         private val structureBuilderService: StructureBuilderService,
                         private val hologramService: HologramService) {
    /**
     * Sets up the structures and holograms of every waystone, or only those in [worldId] when it is given. A waystone
     * whose chunk is not loaded is skipped, because it is set up when its chunk loads (see [executeForChunk]).
     */
    fun execute(worldId: UUID? = null) {
        val warps = if (worldId == null) warpRepository.getAll() else warpRepository.getByWorld(worldId)
        for (warp in warps) build(warp)
    }

    /** Sets up the waystones standing in one chunk, for when that chunk has just loaded. */
    fun executeForChunk(worldId: UUID, chunkX: Int, chunkZ: Int) {
        for (warp in warpRepository.getByWorld(worldId)) {
            if ((warp.position.x shr 4) == chunkX && (warp.position.z shr 4) == chunkZ) build(warp)
        }
    }

    private fun build(warp: Warp) {
        if (!structureBuilderService.isLoaded(warp)) return
        if (structureBuilderService.ensureStructure(warp)) hologramService.spawnHologram(warp)
    }
}
