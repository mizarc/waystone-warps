package dev.mizarc.waystonewarps.infrastructure.services

import org.bukkit.Bukkit
import java.util.UUID

object PermissionWarpCost {
    fun get(playerId: UUID): Double? {
        val player = Bukkit.getPlayer(playerId) ?: return null
        return PermissionNodes.cost(player.hasPermission(PermissionNodes.COST_WILDCARD)) {
            player.effectivePermissions.map { it.permission to it.value }
        }
    }
}
