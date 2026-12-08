package dev.mizarc.waystonewarps.infrastructure.integrations.plan

/**
 * When the old "Waystone Warps" Plan entry (with its 3-column table) needs cleaning up. Pure: no Plan or Bukkit classes.
 *
 * Only 1.9.0 created that entry (it is the first version with Plan support; its config.yml is `config_version` 23).
 * So the clean-up runs on the start that migrates a 23 config, which happens once: the migrator then writes the newer
 * number. A fresh install (no config yet) and older versions never had the entry and are left alone.
 */
object PlanLegacyEntry {
    const val CONFIG_VERSION_OF_1_9_0 = 23

    /** [configVersionBefore] is the `config_version` found on disk before the migrator ran, null for a fresh install. */
    fun isNeeded(configVersionBefore: Int?): Boolean = configVersionBefore == CONFIG_VERSION_OF_1_9_0
}
