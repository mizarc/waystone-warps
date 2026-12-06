package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.warps.Warp

/**
 * Service that handles the building of custom waystone structures.
 */
interface StructureBuilderService {
    /**
     * Builds the waystone structure in the world.
     */
    fun spawnStructure(warp: Warp)

    /**
     * Refreshes the structure with new warp metadata.
     */
    fun updateStructure(warp: Warp)

    /**
     * Reverts the structure back into its base components
     */
    fun revertStructure(warp: Warp)

    /**
     * Destroys the waystone structure in the world.
     */
    fun destroyStructure(warp: Warp)

    /**
     * Builds the structure unless it was already built since the server started.
     *
     * @return True if it was built now, which means its hologram needs setting up too.
     */
    fun ensureStructure(warp: Warp): Boolean {
        spawnStructure(warp)
        return true
    }

    /**
     * Whether the waystone's chunk is loaded. Setting up or taking down a waystone whose chunk is not loaded would
     * load it, so that work is left until the chunk loads by itself.
     */
    fun isLoaded(warp: Warp): Boolean = true
}
