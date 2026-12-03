package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import org.bukkit.plugin.java.JavaPlugin

/** Holds the loaded skin catalog. Call [reload] after config.yml is up to date (on enable and on `/ww reload`). */
class SkinService(private val plugin: JavaPlugin) : SkinCatalogSource {
    @Volatile
    override var catalog: SkinCatalog = SkinCatalog.EMPTY
        private set

    fun reload() {
        catalog = SkinPackLoader(plugin).load()
        plugin.logger.info("Loaded ${catalog.skins.size} skins from ${catalog.packs.size} skin pack(s).")
    }
}
