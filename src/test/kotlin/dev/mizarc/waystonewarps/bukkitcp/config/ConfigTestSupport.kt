package dev.mizarc.waystonewarps.bukkitcp.config

import dev.mizarc.waystonewarps.infrastructure.config.ConfigMigrator
import dev.mizarc.waystonewarps.infrastructure.config.ConfigUpgrader
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import java.nio.file.Files
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

/** Helpers for the config upgrade tests: fixtures built from the bundled config.yml, a temp plugin folder, a recording logger. */
internal object ConfigTestSupport {
    private val resources = File("src/main/resources")

    fun bundled(): YamlConfiguration = YamlConfiguration.loadConfiguration(File(resources, "config.yml"))
    fun latest(): Int = bundled().getInt(ConfigMigrator.VERSION_KEY, 1)

    /** Old top-level sections and the section the skin migration removes: these keys are expected to move or vanish. */
    val MOVED_TOPS = setOf("waystone_skins", "bluemap", "dynmap", "squaremap", "pl3xmap", "bedrock", ConfigMigrator.VERSION_KEY)

    /** A very old config: no version number, the pre-skin-pack section, the pre-integrations map and Bedrock sections. */
    fun ancient(): String = YamlConfiguration().apply {
        set("warp_limit", 5)
        set("teleport_timer", 9)
        set("waystone_skins.MY_SKIN", listOf("STONE", "COBBLESTONE", "STONE", "STONE_BRICKS", "STONE_SLAB"))
        set("bluemap.enabled", false)
        set("bluemap.marker_set_label", "Mine")
        set("bedrock.forms_enabled", false)
        set("platform_replace_blocks", listOf("AIR", "WATER"))
    }.saveToString()

    /** Version 19: everything but `integrations`, with the old map and Bedrock sections and a few later keys missing. */
    fun v19(): String = bundled().apply {
        set(ConfigMigrator.VERSION_KEY, 19)
        set("integrations", null)
        for (key in listOf("usage_stats", "owner_transfer", "skins_global_price", "trash_startup_notice")) set(key, null)
        set("warp_limit", 11)
        set("teleport_cooldown", 77)
        set("bluemap.enabled", false)
        set("bluemap.marker_set_label", "Mine")
        set("dynmap.enabled", true)
        set("bedrock.forms_enabled", false)
    }.saveToString()

    /** One version behind: two keys missing, values changed, an admin-chosen per-world override. */
    fun oneBehind(): String = bundled().apply {
        set(ConfigMigrator.VERSION_KEY, latest() - 1)
        set("skins_global_price", null)
        set("trash_startup_notice", null)
        set("warp_limit", 11)
        set("teleport_cost_worlds.world_nether.max", 80)
    }.saveToString()

    /** Every real config the owner dropped into src/test/resources/config/real/ (name to text). */
    fun real(): List<Pair<String, String>> =
        File("src/test/resources/config/real").listFiles { f -> f.name.endsWith(".yml") }.orEmpty().sortedBy { it.name }
            .map { "real/${it.name}" to it.readText() }

    fun fixtures(): List<Pair<String, String>> =
        listOf("ancient" to ancient(), "v19" to v19(), "oneBehind" to oneBehind()) + real()

    /** One upgrade run in a temp plugin folder. [original] is the file text before the run. */
    class Run(val dir: File, val original: String, val user: YamlConfiguration, val result: ConfigUpgrader.Result, val log: List<String>) {
        val file: File get() = File(dir, "config.yml")
        fun reload(): YamlConfiguration = YamlConfiguration.loadConfiguration(file)
    }

    fun <T> upgrade(
        text: String,
        bundled: YamlConfiguration = bundled(),
        migrations: List<ConfigMigrator.Migration> = ConfigMigrator.MIGRATIONS,
        beforeRun: (File) -> Unit = {},
        block: (Run) -> T
    ): T {
        val dir = Files.createTempDirectory("ww-config").toFile()
        try {
            val file = File(dir, "config.yml").apply { writeText(text) }
            beforeRun(dir)
            val log = ArrayList<String>()
            val logger = Logger.getAnonymousLogger().apply {
                useParentHandlers = false
                addHandler(object : Handler() {
                    override fun publish(record: LogRecord) { log += "${record.level}: ${record.message}" }
                    override fun flush() {}
                    override fun close() {}
                })
            }
            val context = ConfigMigrator.Context(dir, { name -> File(resources, name).takeIf { it.isFile }?.inputStream() }, logger)
            val user = YamlConfiguration.loadConfiguration(file)
            val current = user.getInt(ConfigMigrator.VERSION_KEY, 0)
            val result = ConfigUpgrader.upgrade(user, bundled, context, migrations, current, bundled.getInt(ConfigMigrator.VERSION_KEY, 1))
            return block(Run(dir, text, user, result, log))
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Every key path of [config] that has a value (not a section). */
    fun leaves(config: YamlConfiguration): Set<String> = config.getKeys(true).filter { !config.isConfigurationSection(it) }.toSet()
}
