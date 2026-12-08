package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

import org.bukkit.Bukkit

/**
 * The only WorldGuard entry point `WaystoneWarps` itself calls. This file names no WorldGuard class, so loading it is
 * safe without WorldGuard; the classes that do ([WorldGuardFlags], [WorldGuardRegionRules]) are touched only after the
 * plugin check, inside a Throwable guard.
 */
object WorldGuardSupport {
    /**
     * Registers the flags. Must run in `onLoad()`, because WorldGuard locks its flag registry once it enables.
     * Never throws: with WorldGuard missing, disabled or changed, the plugin simply has no flags.
     */
    fun registerFlags(warning: (String) -> Unit) {
        if (Bukkit.getPluginManager().getPlugin("WorldGuard") == null) return
        try {
            WorldGuardFlags.register()
        } catch (e: Throwable) {
            warning("WorldGuard was found but the waystone flags could not be registered: ${e.message ?: e}")
        }
    }
}
