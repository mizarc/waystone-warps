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

        if (current == latest) return
        if (current > latest) {
            plugin.logger.warning("config.yml is from a newer version of the plugin (config_version $current, " +
                "this plugin uses $latest). It was left unchanged.")
            return
        }

        val backup = File(plugin.dataFolder, "config.yml.backup-v$current")
        if (!backup.exists()) file.copyTo(backup)

        val context = Context(plugin.dataFolder, { plugin.getResource(it) }, plugin.logger)
        for (migration in MIGRATIONS.filter { it.toVersion > current && it.toVersion <= latest }.sortedBy { it.toVersion }) {
            migration.apply(user, context)
            plugin.logger.info("config.yml migrated to version ${migration.toVersion}: ${migration.description}")
        }
        addMissingKeys(user, bundled)
        // Moved keys lost their comments with the move; give them the bundled ones
        if (current < IntegrationConfigMigration.VERSION) {
            try {
                restoreComments(user, bundled, "integrations")
            } catch (e: Exception) {
                plugin.logger.warning("Comments in config.yml could not be restored (${e.message}). The values are fine.")
            }
        }
        user.set(VERSION_KEY, latest)
        user.save(file)
        plugin.logger.info("config.yml updated from version $current to $latest. The old file was saved as ${backup.name}.")
    }

    /** Copies keys (and their comments) that [target] lacks from [source], leaving existing values alone. */
    private fun addMissingKeys(target: ConfigurationSection, source: ConfigurationSection) {
        for (key in source.getKeys(false)) {
            val sourceValue = source.get(key)
            val fullPath = if (source.currentPath.isNullOrEmpty()) key else "${source.currentPath}.$key"
            if (!target.isSet(key)) {
                if (sourceValue is ConfigurationSection) {
                    val created = target.createSection(key)
                    addMissingKeys(created, sourceValue)
                } else {
                    target.set(key, sourceValue)
                }
                target.setComments(key, source.getComments(key))
                target.setInlineComments(key, source.getInlineComments(key))
            } else if (sourceValue is ConfigurationSection && fullPath !in FREE_FORM_SECTIONS) {
                val existing = target.getConfigurationSection(key)
                if (existing != null) addMissingKeys(existing, sourceValue)
            }
        }
    }

    /** Gives the keys under [path] that have no comment the comment of the same key in [source]. Existing comments stay. */
    private fun restoreComments(target: YamlConfiguration, source: YamlConfiguration, path: String) {
        if (target.isSet(path)) {
            if (target.getComments(path).isEmpty()) target.setComments(path, source.getComments(path))
            if (target.getInlineComments(path).isEmpty()) target.setInlineComments(path, source.getInlineComments(path))
        }
        val section = source.getConfigurationSection(path) ?: return
        for (key in section.getKeys(false)) restoreComments(target, source, "$path.$key")
    }

    companion object {
        const val VERSION_KEY = "config_version"

        /** Sections whose entries are chosen by the admin, so deleted or added entries must not be touched. */
        private val FREE_FORM_SECTIONS = setOf("teleport_cost_worlds")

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
        private val MIGRATIONS: List<Migration> = listOf(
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
