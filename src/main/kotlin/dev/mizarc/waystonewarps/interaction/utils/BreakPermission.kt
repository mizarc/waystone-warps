package dev.mizarc.waystonewarps.interaction.utils

import java.util.UUID

/**
 * Who may break a waystone. Only the owner, or someone holding the bypass permission, can. Co-owners cannot, so they
 * are deliberately not a parameter here. Kept free of Bukkit types so it can be unit tested.
 */
object BreakPermission {
    const val BYPASS = "waystonewarps.bypass.break"

    fun mayBreak(breakerId: UUID, ownerId: UUID, hasBypass: Boolean): Boolean = breakerId == ownerId || hasBypass
}
