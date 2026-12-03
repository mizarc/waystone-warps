package dev.mizarc.waystonewarps.interaction.utils

import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.io.File
import java.io.InputStreamReader

/**
 * The item shown for each button in the menus, read from icons.yml so server admins can change them.
 *
 * icons.yml in the plugin folder only needs the keys an admin wants to change. Any key it leaves out, or fills in
 * with something that isn't an item, falls back to the icons.yml bundled in the jar. Bedrock buttons use the same
 * keys, with the item turned into the nearest Bedrock texture path.
 */
object MenuIcons {
    private var plugin: Plugin? = null
    private var custom = YamlConfiguration()
    private var bundled = YamlConfiguration()
    private val warned = mutableSetOf<String>()

    /** Reads icons.yml, creating it in the plugin folder the first time. Also used to reload it. */
    fun load(plugin: Plugin) {
        this.plugin = plugin
        val file = File(plugin.dataFolder, "icons.yml")
        if (!file.exists()) plugin.saveResource("icons.yml", false)
        bundled = plugin.getResource("icons.yml")?.use {
            YamlConfiguration.loadConfiguration(InputStreamReader(it, Charsets.UTF_8))
        } ?: YamlConfiguration()
        custom = YamlConfiguration.loadConfiguration(file)
        warned.clear()
    }

    fun material(key: String): Material {
        custom.getString(key)?.let { value ->
            parse(value)?.let { return it }
            warnOnce(key, "icons.yml: '$value' for '$key' is not a valid item, using the default.")
        }
        bundled.getString(key)?.let { value -> parse(value)?.let { return it } }
        warnOnce(key, "icons.yml: no icon is defined for '$key'.")
        return Material.STONE
    }

    fun item(key: String): ItemStack = ItemStack(material(key))

    /** The Bedrock texture path for a button. */
    fun texture(key: String): String = textureOf(material(key))

    /**
     * The Bedrock texture path for a Java item. Looked up in the bundled table built from Mojang's Bedrock texture
     * index (see [BedrockTextures]); an item the table lacks falls back to a guess from its name, and a wrong guess just
     * shows no image.
     */
    fun textureOf(material: Material): String {
        val id = runCatching { material.key.key }.getOrNull()  // legacy materials have no key
        id?.let { BedrockTextures.lookup(it) }?.let { return it }
        val name = material.name.lowercase()
        if (!material.isBlock) return "textures/items/$name"
        val bedrockName = BLOCK_RULES.firstNotNullOfOrNull { (suffix, build) ->
            if (name.endsWith(suffix)) build(name.removeSuffix(suffix)) else null
        } ?: name
        return "textures/blocks/$bedrockName"
    }

    private fun parse(value: String): Material? {
        val material = Material.matchMaterial(value.trim()) ?: return null
        return if (material.isItem && !material.isAir) material else null
    }

    private fun warnOnce(key: String, message: String) {
        if (warned.add(key)) plugin?.logger?.warning(message)
    }

    private val BLOCK_RULES: List<Pair<String, (String) -> String>> = listOf(
        "_planks" to { x -> "planks_$x" },
        "_log" to { x -> "log_$x" },
        "_wool" to { x -> "wool_colored_$x" },
        "_concrete" to { x -> "concrete_$x" },
        "_stained_glass" to { x -> "glass_$x" },
        "_terracotta" to { x -> "hardened_clay_stained_$x" }
    )
}
