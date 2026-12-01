package dev.mizarc.waystonewarps.interaction.utils

import org.bukkit.entity.Player
import java.util.UUID

object PermissionHelper {
    /**
     * Checks if a player can modify a waystone (they own it, co-own it, or have admin permission).
     */
    fun canModifyWaystone(
        player: Player,
        waystoneOwnerId: UUID,
        adminPermission: String,
        coOwnerIds: List<UUID> = emptyList()
    ): Boolean {
        // Players can always modify their own waystones, and co-owners can modify the ones they help run
        if (player.uniqueId == waystoneOwnerId || coOwnerIds.contains(player.uniqueId)) {
            return true
        }

        // Check if player has the specific admin permission
        return player.hasPermission(adminPermission)
    }

    /**
     * Checks if a player can change access control (public/private) on a waystone
     */
    fun canChangeAccessControl(player: Player, waystoneOwnerId: UUID, coOwnerIds: List<UUID> = emptyList()): Boolean {
        return canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.access_control", coOwnerIds)
    }

    /**
     * Checks if a player can manage the whitelist on a waystone
     */
    fun canManageWhitelist(player: Player, waystoneOwnerId: UUID, coOwnerIds: List<UUID> = emptyList()): Boolean {
        return canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.manage_players", coOwnerIds)
    }

    /**
     * Checks if a player can rename a waystone
     */
    fun canRename(player: Player, waystoneOwnerId: UUID, coOwnerIds: List<UUID> = emptyList()): Boolean {
        return canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.rename", coOwnerIds)
    }

    /**
     * Checks if a player can change the icon of a waystone
     */
    fun canChangeIcon(player: Player, waystoneOwnerId: UUID, coOwnerIds: List<UUID> = emptyList()): Boolean {
        return canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.icon", coOwnerIds)
    }

    /**
     * Checks if a player can relocate a waystone
     */
    fun canRelocate(player: Player, waystoneOwnerId: UUID, coOwnerIds: List<UUID> = emptyList()): Boolean {
        return canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.relocate", coOwnerIds)
    }

    /**
     * Checks if a player can add or remove co-owners. Co-owners cannot appoint other co-owners.
     */
    fun canManageCoOwners(player: Player, waystoneOwnerId: UUID): Boolean {
        return player.uniqueId == waystoneOwnerId || player.hasPermission("waystonewarps.bypass.manage_players")
    }
}
