package dev.mizarc.waystonewarps.infrastructure.config

import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

/** Runs [ConfigValidator] against the live config and logs what it finds. Never throws and never stops the plugin. */
object ConfigValidatorBukkit {
    fun run(config: FileConfiguration, catalog: SkinCatalog, groups: List<WarpGroup>, logger: Logger) {
        try {
            val input = ConfigValidator.Input(
                get = { path -> config.get(path) },
                childKeys = { path -> config.getConfigurationSection(path)?.getKeys(false) ?: emptySet() },
                materialExists = { name -> Material.matchMaterial(name) != null },
                worldNames = Bukkit.getWorlds().map { it.name }.toSet(),
                skinKeys = catalog.skins.map { it.key }.toSet(),
                groupNames = groups.map { it.name }.toSet()
            )
            for (problem in ConfigValidator.validate(input)) logger.warning("config.yml: $problem")
        } catch (e: Throwable) {
            logger.warning("Could not check config.yml: ${e.message}")
        }
    }
}
