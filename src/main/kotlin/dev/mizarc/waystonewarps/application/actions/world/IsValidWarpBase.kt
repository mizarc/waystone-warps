package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource

class IsValidWarpBase(private val skinCatalogSource: SkinCatalogSource) {
    /** Whether [blockName], the block under a lodestone, starts a waystone with one of the skins buildable by hand. */
    fun execute(blockName: String): Boolean {
        return skinCatalogSource.baseCatalog.creationSkinForBase(blockName) != null
    }
}
