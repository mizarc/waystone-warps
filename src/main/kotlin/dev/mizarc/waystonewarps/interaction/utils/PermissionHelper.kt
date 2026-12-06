package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import org.bukkit.entity.Player
import java.util.UUID

/**
 * The `granted` parameters are what the player may do as a co-owner of this waystone (see `GetCoOwnerPermissions`).
 * The default, [CoOwnerPermissions.NONE], is right for anyone who is not a co-owner.
 */
object PermissionHelper {
    /**
     * Checks if a player can modify a waystone: they own it, they are a co-owner who was allowed this particular
     * thing ([coOwnerAllowed]), or they have the admin permission.
     */
    fun canModifyWaystone(
        player: Player,
        waystoneOwnerId: UUID,
        adminPermission: String,
        coOwnerAllowed: Boolean = false
    ): Boolean {
        // Players can always modify their own waystones
        if (player.uniqueId == waystoneOwnerId || coOwnerAllowed) {
            return true
        }

        // Check if player has the specific admin permission
        return player.hasPermission(adminPermission)
    }

    /** Checks if a player can change access control (public/private) on a waystone */
    fun canChangeAccessControl(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.access_control", granted.has(CoOwnerPermission.ACCESS))

    /** Checks if a player can manage the whitelist on a waystone */
    fun canManageWhitelist(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.manage_players", granted.has(CoOwnerPermission.PLAYERS))

    /** Checks if a player can rename a waystone */
    fun canRename(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.rename", granted.has(CoOwnerPermission.RENAME))

    /** Checks if a player can change the icon of a waystone */
    fun canChangeIcon(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.icon", granted.has(CoOwnerPermission.ICON))

    /**
     * Checks if a player can change the skin of a waystone, in the skin menu or by swapping the slab. Admins who may
     * open any management menu have always been able to.
     */
    fun canChangeSkin(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.open_menu", granted.has(CoOwnerPermission.SKIN))

    /**
     * Checks if a player can put a waystone in a group or take it out. Admins who may rename (which is what the
     * group button used to check) still can.
     */
    fun canAssignGroup(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.rename", granted.has(CoOwnerPermission.GROUP))

    /** Checks if a player can relocate a waystone */
    fun canRelocate(player: Player, waystoneOwnerId: UUID, granted: CoOwnerPermissions = CoOwnerPermissions.NONE): Boolean =
        canModifyWaystone(player, waystoneOwnerId, "waystonewarps.bypass.relocate", granted.has(CoOwnerPermission.MOVE))

    /**
     * Checks if a player can add or remove co-owners, or choose what a co-owner may do. Co-owners cannot do this.
     */
    fun canManageCoOwners(player: Player, waystoneOwnerId: UUID): Boolean {
        return player.uniqueId == waystoneOwnerId || player.hasPermission("waystonewarps.bypass.manage_players")
    }
}
