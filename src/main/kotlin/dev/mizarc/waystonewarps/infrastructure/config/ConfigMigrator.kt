package dev.mizarc.waystonewarps.infrastructure.config

import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.util.logging.Logger

/**
 * Brings a server's config.yml up to date with the one bundled in the jar, without replacing it.
 *
 * The bundled config.yml carries a `config_version` number. When the server's file has a lower number (or none),
 * the migrator backs the file up, runs the migrations for the versions in between, adds any keys the server's file
 * is missing (with their comments), and writes the new version number. The server's own values are never overwritten.
 * When the numbers match, nothing is touched, so values an admin deleted on purpose stay deleted.
 *
 * To change the config in a release: edit config.yml, raise `config_version` in it, and when a key was renamed or
 * removed, add a [Migration] for the new version to [MIGRATIONS]. New keys need no migration.
 */
class ConfigMigrator(private val plugin: JavaPlugin) {
    /** One step that moves a config from the version before [toVersion] to [toVersion]. */
    class Migration(val toVersion: Int, val description: String, val apply: (YamlConfiguration, Context) -> Unit)

    /** What a migration may touch besides the config: the data folder, bundled resources and the logger. */
    class Context(val dataFolder: File, val openResource: (String) -> InputStream?, val logger: Logger)

    /** Reads config.yml from disk, updates it if it is out of date, and reloads the plugin's config. */
    fun run() {
        try {
            update()
        } catch (e: Exception) {
            plugin.logger.severe("config.yml could not be updated (${e.message}). Using it as it is.")
        }
        plugin.reloadConfig()
    }

    private fun update() {
        val bundled = plugin.getResource("config.yml")?.use {
            YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8))
        } ?: return
        val latest = bundled.getInt(VERSION_KEY, 1)
        val file = File(plugin.dataFolder, "config.yml")
        val user = YamlConfiguration.loadConfiguration(file)
        val current = user.getInt(VERSION_KEY, 0)
        val context = Context(plugin.dataFolder, { plugin.getResource(it) }, plugin.logger)
        ConfigUpgrader.upgrade(user, bundled, context, MIGRATIONS, current, latest)
    }

    companion object {
        const val VERSION_KEY = "config_version"

        /** Moves a value to a new key, for use in migrations. Does nothing if the old key is not set. */
        fun renameKey(config: YamlConfiguration, oldKey: String, newKey: String) {
            if (!config.isSet(oldKey)) return
            if (!config.isSet(newKey)) config.set(newKey, config.get(oldKey))
            config.set(oldKey, null)
        }

        /**
         * Migrations in the order they were added. Version 1 is the first versioned config, so it needs none.
         * Example for a later release:
         *   Migration(4, "renamed boss_bar_enabled") { config, _ -> renameKey(config, "boss_bar_enabled", "teleport_boss_bar") }
         */
        internal val MIGRATIONS: List<Migration> = listOf(
            Migration(3, "waystone_skins moved to skin packs") { config, context -> SkinPackMigration.migrate(config, context) },
            Migration(IntegrationConfigMigration.VERSION, "web map and Bedrock options moved into integrations:") { config, context ->
                val moved = IntegrationConfigMigration.migrate(IntegrationConfigMigration.Config(
                    childKeys = { path -> config.getConfigurationSection(path)?.getKeys(false) ?: emptySet() },
                    isValueSet = { path -> config.isSet(path) && config.get(path) !is ConfigurationSection },
                    get = { path -> config.get(path) },
                    set = { path, value -> config.set(path, value) }
                ))
                context.logger.info("Moved ${moved.size} option(s) into integrations:.")
            }
        )
    }
}
