package dev.mizarc.waystonewarps.domain.coowner

import java.util.UUID

/**
 * Tracks which players the owner of a warp has trusted to help manage it, and what each of them may do.
 */
interface CoOwnerRepository {
    fun isCoOwner(warpId: UUID, playerId: UUID): Boolean
    fun coOwnersOf(warpId: UUID): List<UUID>
    fun warpsCoOwnedBy(playerId: UUID): List<UUID>

    /** Makes the player a co-owner with every permission. Does nothing if they already are one. */
    fun grant(warpId: UUID, playerId: UUID)
    fun revoke(warpId: UUID, playerId: UUID)
    fun revokeAll(warpId: UUID)

    /**
     * What the player may do on the waystone as a co-owner: [CoOwnerPermissions.NONE] for anyone who is not one.
     * The default says every co-owner may do everything, which is how co-owners worked before permissions existed.
     */
    fun permissionsOf(warpId: UUID, playerId: UUID): CoOwnerPermissions =
        if (isCoOwner(warpId, playerId)) CoOwnerPermissions.ALL else CoOwnerPermissions.NONE

    /** Replaces what a co-owner may do. Does nothing for a player who is not a co-owner. */
    fun setPermissions(warpId: UUID, playerId: UUID, permissions: CoOwnerPermissions)

    /** True when the player is a co-owner of the waystone and has [permission]. */
    fun hasPermission(warpId: UUID, playerId: UUID, permission: CoOwnerPermission): Boolean =
        permissionsOf(warpId, playerId).has(permission)
}
