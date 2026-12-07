package dev.mizarc.waystonewarps.infrastructure.integrations

/**
 * Read-only view of one config section, so options can be read (and unit tested) without Bukkit. Keys are relative to
 * the section. [ConfigValueSource] is the real one over config.yml.
 */
interface ValueSource {
    fun getString(key: String): String?
    fun getInt(key: String, default: Int): Int
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getStringList(key: String): List<String>
}
