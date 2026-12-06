package dev.mizarc.waystonewarps.infrastructure.config

import dev.mizarc.waystonewarps.domain.skins.LegacySkins
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.io.InputStreamReader

/**
 * Config version 3: the `waystone_skins` section moved to `skins/<pack>.yml` files listed in `skin_packs`.
 * Untouched defaults just use the shipped `default` pack. Customised skins are written to `skins/legacy.yml`
 * (a free name is picked, nothing is overwritten) and that pack replaces `default`, so no skin is lost or duplicated.
 */
object SkinPackMigration {
    fun migrate(config: YamlConfiguration, context: ConfigMigrator.Context) {
        val section = config.getConfigurationSection("waystone_skins") ?: return
        if (config.isSet("skin_packs")) return
        val old = section.getKeys(false).associateWith { section.getStringList(it) }
        config.set("waystone_skins", null)
        if (old.isEmpty()) return

        val defaults = context.openResource("skins/default.yml")?.use { stream ->
            val skins = YamlConfiguration.loadConfiguration(InputStreamReader(stream, Charsets.UTF_8))
                .getConfigurationSection("skins")
            if (skins == null) emptyMap<String, List<String>>()
            else skins.getKeys(false).associateWith { skins.getStringList("$it.blocks") }
        }.orEmpty()
        if (LegacySkins.matchesDefaults(old, defaults)) return

        val dir = File(context.dataFolder, "skins").apply { mkdirs() }
        var name = "legacy"
        var n = 2
        while (File(dir, "$name.yml").exists()) name = "legacy-${n++}"

        val pack = YamlConfiguration()
        pack.set("displayname", "&fPrevious skins")
        pack.set("description", "Skins from your old waystone_skins config section.")
        pack.set("icon", "LODESTONE")
        for ((key, blocks) in old) pack.set("skins.$key.blocks", blocks)
        pack.save(File(dir, "$name.yml"))
        config.set("skin_packs", listOf(name))
        copyBundledComment(config, context)
        context.logger.info("Moved your customised waystone_skins to skins/$name.yml and enabled it as a skin pack.")
    }

    /** Setting the key here stops the migrator copying its comment later, so bring the bundled explanation along. */
    private fun copyBundledComment(config: YamlConfiguration, context: ConfigMigrator.Context) {
        runCatching {
            context.openResource("config.yml")?.use { stream ->
                val bundled = YamlConfiguration.loadConfiguration(InputStreamReader(stream, Charsets.UTF_8))
                config.setComments("skin_packs", bundled.getComments("skin_packs"))
                config.setInlineComments("skin_packs", bundled.getInlineComments("skin_packs"))
            }
        }
    }
}
