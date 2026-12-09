package dev.mizarc.waystonewarps.infrastructure.services

import org.bukkit.Bukkit
import java.util.UUID

object PermissionWarpTimer {
    fun get(playerId: UUID): Int? {
        val player = Bukkit.getPlayer(playerId) ?: return null
        return PermissionNodes.timer(player.hasPermission(PermissionNodes.TIMER_WILDCARD)) {
            player.effectivePermissions.map { it.permission to it.value }
        }
    }
}
