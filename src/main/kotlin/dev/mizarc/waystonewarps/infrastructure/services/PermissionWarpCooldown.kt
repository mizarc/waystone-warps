package dev.mizarc.waystonewarps.infrastructure.services

import org.bukkit.Bukkit
import java.util.UUID

object PermissionWarpCooldown {
    fun get(playerId: UUID): Int? {
        val player = Bukkit.getPlayer(playerId) ?: return null
        return PermissionNodes.cooldown(player.hasPermission(PermissionNodes.COOLDOWN_WILDCARD)) {
            player.effectivePermissions.map { it.permission to it.value }
        }
    }
}
