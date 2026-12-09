package dev.mizarc.waystonewarps.infrastructure.config

import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File

/**
 * The upgrade step of [ConfigMigrator] as a plain function, so it can be tested on temporary files without a plugin.
 * Behaviour is exactly what [ConfigMigrator] always did: nothing when the versions match, a warning and no change when
 * the file is newer, otherwise a backup (`config.yml.backup-v<current>`, never overwritten), the migrations in between,
 * the missing keys with their comments, the new version number, and a save of `<dataFolder>/config.yml`.
 */
object ConfigUpgrader {
    enum class Outcome { UP_TO_DATE, KEPT_NEWER, UPDATED }

    /** What happened: the outcome, the versions of the migrations that ran, and the backup file when one exists. */
    class Result(val outcome: Outcome, val applied: List<Int> = emptyList(), val backup: File? = null)

    /** Sections whose entries are chosen by the admin, so deleted or added entries must not be touched. */
    private val FREE_FORM_SECTIONS = setOf("teleport_cost_worlds")

    fun upgrade(
        user: YamlConfiguration,
        bundled: YamlConfiguration,
        context: ConfigMigrator.Context,
        migrations: List<ConfigMigrator.Migration>,
        current: Int,
        latest: Int
    ): Result {
        if (current == latest) return Result(Outcome.UP_TO_DATE)
        if (current > latest) {
            context.logger.warning("config.yml is from a newer version of the plugin (config_version $current, " +
                "this plugin uses $latest). It was left unchanged.")
            return Result(Outcome.KEPT_NEWER)
        }

        val file = File(context.dataFolder, "config.yml")
        val backup = File(context.dataFolder, "config.yml.backup-v$current")
        if (!backup.exists()) file.copyTo(backup)

        val applied = ArrayList<Int>()
        for (migration in migrations.filter { it.toVersion > current && it.toVersion <= latest }.sortedBy { it.toVersion }) {
            migration.apply(user, context)
            applied += migration.toVersion
            context.logger.info("config.yml migrated to version ${migration.toVersion}: ${migration.description}")
        }
        addMissingKeys(user, bundled)
        // Moved keys lost their comments with the move; give them the bundled ones
        if (current < IntegrationConfigMigration.VERSION) {
            try {
                restoreComments(user, bundled, "integrations")
            } catch (e: Exception) {
                context.logger.warning("Comments in config.yml could not be restored (${e.message}). The values are fine.")
            }
        }
        user.set(ConfigMigrator.VERSION_KEY, latest)
        user.save(file)
        context.logger.info("config.yml updated from version $current to $latest. The old file was saved as ${backup.name}.")
        return Result(Outcome.UPDATED, applied, backup)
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
}
