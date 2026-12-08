package dev.mizarc.waystonewarps.infrastructure.services

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStreamReader

/** Checks a file path written in config.yml before it is used, so a setting can never point outside the plugin folder. */
object OverridePath {
    /** `overrides\x.yml` / `overrides/x.yml` -> `overrides/x.yml`; null for an empty, absolute or `..` path or a non-YAML file. */
    fun clean(raw: String?): String? {
        val path = (raw ?: return null).trim().replace('\\', '/')
        if (path.isEmpty() || path.startsWith("/")) return null
        if (path.contains(':') || path.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        if (!path.endsWith(".yml", ignoreCase = true) && !path.endsWith(".yaml", ignoreCase = true)) return null
        return path
    }
}

/**
 * The blocks swapped for a platform on arrival (`platform_replace_blocks`). config.yml names a file inside the plugin
 * folder, `overrides/platform_replace_blocks.yml` by default (written from the jar when missing), whose `blocks:` list
 * is read here. Call [reload] on enable and on `/ww reload`. Never throws: a missing, unreadable or badly written file
 * is warned about and the list built into the jar is used, so players never fall through a waystone's spot.
 * An old config.yml that still holds the list itself is read by ConfigServiceBukkit, not here.
 */
class PlatformBlocksFile(private val plugin: JavaPlugin) {
    @Volatile
    var blocks: Set<String> = emptySet()
        private set

    fun reload() {
        if (plugin.config.isList(KEY)) return
        val raw = plugin.config.getString(KEY)
        val path = OverridePath.clean(raw)
        if (path == null) {
            warn("$KEY '${raw.orEmpty()}' is not a .yml file inside the plugin folder (like $DEFAULT_PATH), so the built-in list is used")
            blocks = builtIn()
            return
        }
        val file = File(plugin.dataFolder, path)
        if (!file.exists() && path.equals(DEFAULT_PATH, ignoreCase = true)) writeDefault()
        val inside = runCatching { file.canonicalFile.startsWith(plugin.dataFolder.canonicalFile) }.getOrDefault(false)
        if (!inside || !file.isFile) {
            warn("$path does not exist, so the built-in list is used")
            blocks = builtIn()
            return
        }
        val yaml = try {
            YamlConfiguration.loadConfiguration(file)
        } catch (e: Exception) {
            warn("$path could not be read (${e.message}), so the built-in list is used")
            blocks = builtIn()
            return
        }
        if (!yaml.isList("blocks")) {
            warn("$path has no 'blocks:' list, so the built-in list is used")
            blocks = builtIn()
            return
        }
        blocks = names(yaml)
    }

    private fun names(yaml: YamlConfiguration): Set<String> =
        yaml.getStringList("blocks").map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()

    private fun builtIn(): Set<String> =
        plugin.getResource(DEFAULT_PATH)?.use {
            names(YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8)))
        }.orEmpty()

    private fun writeDefault() {
        try {
            plugin.saveResource(DEFAULT_PATH, false)
        } catch (e: Exception) {
            warn("could not write $DEFAULT_PATH (${e.message})")
        }
    }

    private fun warn(message: String) = plugin.logger.warning("Platform blocks: $message")

    private companion object {
        const val KEY = "platform_replace_blocks"
        const val DEFAULT_PATH = "overrides/platform_replace_blocks.yml"
    }
}
