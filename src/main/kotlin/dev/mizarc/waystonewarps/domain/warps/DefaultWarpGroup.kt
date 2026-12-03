package dev.mizarc.waystonewarps.domain.warps

/** Finds the group named by the `default_group` setting. */
object DefaultWarpGroup {
    /**
     * The group whose name matches [configured], ignoring case and colour codes, or null when nothing is configured
     * or no group matches. The setting is typed like a player would type it, so `&6Travel` finds the group `Travel`.
     */
    fun resolve(configured: String, groups: Collection<WarpGroup>): WarpGroup? {
        val wanted = WarpNames.plain(WarpNames.fromTyped(configured)).trim()
        if (wanted.isEmpty()) return null
        return groups.firstOrNull { WarpNames.plain(it.name).trim().equals(wanted, ignoreCase = true) }
    }
}
