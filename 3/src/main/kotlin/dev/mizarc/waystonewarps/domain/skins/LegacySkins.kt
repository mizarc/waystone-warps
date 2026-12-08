package dev.mizarc.waystonewarps.domain.skins

object LegacySkins {
    /** True if an old `waystone_skins` section is exactly the shipped defaults (same keys, same five blocks each). */
    fun matchesDefaults(old: Map<String, List<String>>, defaults: Map<String, List<String>>): Boolean {
        if (old.isEmpty() || old.keys != defaults.keys) return false
        return old.all { (key, blocks) -> norm(blocks) == norm(defaults.getValue(key)) }
    }

    private fun norm(blocks: List<String>) = blocks.map { it.trim().uppercase() }
}
