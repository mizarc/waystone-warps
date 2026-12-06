package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.skins.SkinPackParser
import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStreamReader

/** Reads the packs listed under `skin_packs` in config.yml from `skins/<name>.yml`. Never throws; problems are warned and skipped. */
class SkinPackLoader(private val plugin: JavaPlugin) {
    private val parser = SkinPackParser(
        isBlock = { Material.getMaterial(it)?.let { m -> m.isBlock && !m.isAir } == true },
        isItem = { Material.getMaterial(it)?.let { m -> m.isItem && !m.isAir } == true },
        isParticle = { SkinEffectPlayer.particleOf(it) != null }
    )

    fun load(): SkinCatalog {
        ensureDefaultFile()
        val names = if (plugin.config.isList("skin_packs")) plugin.config.getStringList("skin_packs") else listOf("default")
        val packs = names.map { it.trim().removeSuffix(".yml") }.filter { it.isNotEmpty() }.distinct().mapNotNull { loadPack(it) }
        val catalog = SkinCatalog.build(packs) { plugin.logger.warning("Skins: $it") }
        if (catalog.skins.isNotEmpty()) return catalog

        plugin.logger.warning("Skins: no usable skins were loaded, using the built-in default pack. Check skin_packs in config.yml.")
        val fallback = plugin.getResource("skins/default.yml")?.use {
            toPack("default", YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8)), "built-in default pack")
        }
        return SkinCatalog.build(listOfNotNull(fallback))
    }

    private fun ensureDefaultFile() {
        try {
            if (!File(plugin.dataFolder, "skins/default.yml").exists()) plugin.saveResource("skins/default.yml", false)
        } catch (e: Exception) {
            plugin.logger.warning("Skins: could not write skins/default.yml (${e.message})")
        }
    }

    /** Writes a pack that ships inside the jar (skins/<name>.yml) the first time it is listed. Never overwrites. */
    private fun ensureBundledFile(name: String) {
        try {
            if (File(plugin.dataFolder, "skins/$name.yml").exists()) return
            plugin.getResource("skins/$name.yml")?.close() ?: return
            plugin.saveResource("skins/$name.yml", false)
        } catch (e: Exception) {
            plugin.logger.warning("Skins: could not write skins/$name.yml (${e.message})")
        }
    }

    private fun loadPack(name: String): SkinPack? {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) {
            plugin.logger.warning("Skins: '$name' in skin_packs is not a valid pack name, skipped")
            return null
        }
        ensureBundledFile(name)
        val file = File(plugin.dataFolder, "skins/$name.yml")
        if (!file.isFile) {
            plugin.logger.warning("Skins: skins/$name.yml does not exist, skipped")
            return null
        }
        return try {
            toPack(name, YamlConfiguration.loadConfiguration(file), "skins/$name.yml")
        } catch (e: Exception) {
            plugin.logger.warning("Skins: skins/$name.yml could not be read (${e.message}), skipped")
            null
        }
    }

    private fun toPack(id: String, yaml: YamlConfiguration, where: String): SkinPack? =
        parser.parse(id, toPlain(yaml)) { plugin.logger.warning("Skins: $where: $it") }

    /** Bukkit sections to plain maps so the parser stays free of Bukkit types. */
    private fun toPlain(section: ConfigurationSection): Map<String, Any?> =
        section.getKeys(false).associateWith { key ->
            val value = section.get(key)
            if (value is ConfigurationSection) toPlain(value) else value
        }
}
