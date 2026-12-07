package dev.mizarc.waystonewarps.infrastructure.config

/**
 * Config version 20: the options of the web maps and of Bedrock moved under one `integrations:` section
 * (`bluemap:` -> `integrations.maps.bluemap:`, `bedrock:` -> `integrations.bedrock:`).
 *
 * A value the server already has is copied to its new place and the old key is removed. A value that is already set
 * at the new place is never overwritten, so running this twice (or on a half-edited file) changes nothing more.
 * Every key under an old section moves, including ones this plugin does not know. Pure Kotlin over [Config] so it is
 * unit tested without Bukkit's YAML; [ConfigMigrator] wraps the real config in it.
 */
object IntegrationConfigMigration {
    /** The config version this migration produces. */
    const val VERSION = 20

    /** Old top-level section to its new path. */
    val MOVES: List<Pair<String, String>> = listOf(
        "bluemap" to "integrations.maps.bluemap",
        "dynmap" to "integrations.maps.dynmap",
        "squaremap" to "integrations.maps.squaremap",
        "pl3xmap" to "integrations.maps.pl3xmap",
        "bedrock" to "integrations.bedrock"
    )

    /** The part of a config this migration needs, by dotted path. */
    class Config(
        /** The child keys of a section, or empty for a value or a missing path. */
        val childKeys: (String) -> Set<String>,
        /** True when a value (not just a section) is set at the path. */
        val isValueSet: (String) -> Boolean,
        val get: (String) -> Any?,
        /** Sets the value at the path; null removes it. */
        val set: (String, Any?) -> Unit
    )

    /** Moves the old keys. Returns the new paths that received a value, for the log. */
    fun migrate(config: Config): List<String> {
        val moved = ArrayList<String>()
        for ((old, new) in MOVES) moveTree(config, old, new, moved)
        return moved
    }

    private fun moveTree(config: Config, old: String, new: String, moved: MutableList<String>) {
        val children = config.childKeys(old)
        if (children.isNotEmpty()) {
            for (key in children) moveTree(config, "$old.$key", "$new.$key", moved)
        } else if (config.isValueSet(old) && !config.isValueSet(new)) {
            config.set(new, config.get(old))
            moved += new
        }
        config.set(old, null)
    }
}