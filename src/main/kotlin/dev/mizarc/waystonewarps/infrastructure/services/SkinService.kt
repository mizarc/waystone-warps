package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import org.bukkit.plugin.java.JavaPlugin

/**
 * Holds the loaded skin catalog. Call [reload] after config.yml is up to date (on enable and on `/ww reload`).
 *
 * [allPrice] is asked on every read of [catalog] (`skins_global_price`, null while it is off), so switching it needs no
 * restart and every menu and the skin change see the same prices. Pass it by name: a trailing lambda would bind to
 * the wrong parameter.
 */
class SkinService(private val plugin: JavaPlugin, private val allPrice: () -> SkinCost? = { null }) : SkinCatalogSource {
    @Volatile
    override var baseCatalog: SkinCatalog = SkinCatalog.EMPTY
        private set

    /** The priced copy of [base], kept so a menu does not copy every skin on each read. */
    private class Priced(val base: SkinCatalog, val price: SkinCost, val catalog: SkinCatalog)

    @Volatile
    private var priced: Priced? = null

    override val catalog: SkinCatalog
        get() {
            val price = allPrice() ?: return baseCatalog
            val base = baseCatalog
            priced?.let { if (it.base === base && it.price == price) return it.catalog }
            val built = Priced(base, price, base.withCost(price))
            priced = built
            return built.catalog
        }

    fun reload() {
        val loaded = SkinPackLoader(plugin).load()
        baseCatalog = loaded
        plugin.logger.info("Loaded ${loaded.skins.size} skins from ${loaded.packs.size} skin pack(s).")
    }
}
