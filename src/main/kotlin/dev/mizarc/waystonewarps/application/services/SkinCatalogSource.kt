package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.skins.SkinCatalog

/** Gives the current skin catalog. A reload swaps it, so read [catalog] each time instead of keeping it. */
interface SkinCatalogSource {
    /** The catalog as players see it: every skin has the one price of `skins_global_price` while it is on. Use it for menus and for charging. */
    val catalog: SkinCatalog

    /**
     * The catalog with the costs written in the skin packs, whatever `skins_global_price` says. Use it where a skin is
     * FOUND by its cost or block (the shift-right-click slab, building by hand) and for the original block of a skin
     * that has no payment recorded.
     */
    val baseCatalog: SkinCatalog get() = catalog
}
