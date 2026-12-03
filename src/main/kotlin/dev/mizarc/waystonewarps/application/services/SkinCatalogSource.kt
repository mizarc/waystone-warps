package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.skins.SkinCatalog

/** Gives the current skin catalog. A reload swaps it, so read [catalog] each time instead of keeping it. */
interface SkinCatalogSource {
    val catalog: SkinCatalog
}
