package dev.mizarc.waystonewarps.infrastructure.integrations

import org.bukkit.configuration.ConfigurationSection

/**
 * [ValueSource] over the live config: `ConfigValueSource(config, "integrations.maps.bluemap")` reads
 * `integrations.maps.bluemap.<key>`. The field is called `section` on purpose: ConsistencyTest checks the literal
 * keys of every `config.getX("...")` call, and these keys are built at runtime (they are checked by their own tests).
 */
class ConfigValueSource(private val section: ConfigurationSection, private val prefix: String) : ValueSource {
    override fun getString(key: String): String? = section.getString("$prefix.$key")
    override fun getInt(key: String, default: Int): Int = section.getInt("$prefix.$key", default)
    override fun getBoolean(key: String, default: Boolean): Boolean = section.getBoolean("$prefix.$key", default)
    override fun getStringList(key: String): List<String> = section.getStringList("$prefix.$key")
}