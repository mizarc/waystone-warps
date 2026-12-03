package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog

class GetAllWarpSkins(private val skinCatalogSource: SkinCatalogSource) {
    fun execute(): SkinCatalog {
        return skinCatalogSource.catalog
    }
}
