package dev.mizarc.waystonewarps.infrastructure.services

import org.bukkit.Bukkit
import java.util.UUID

object PermissionWarpLimit {
    fun get(playerId: UUID): Int? {
        val player = Bukkit.getPlayer(playerId) ?: return null
        return PermissionNodes.limit(player.hasPermission(PermissionNodes.LIMIT_WILDCARD)) {
            player.effectivePermissions.map { it.permission to it.value }
        }
    }
}
