package dev.mizarc.waystonewarps.domain.coowner

import java.util.UUID

/**
 * Tracks which players the owner of a warp has trusted to help manage it.
 */
interface CoOwnerRepository {
    fun isCoOwner(warpId: UUID, playerId: UUID): Boolean
    fun coOwnersOf(warpId: UUID): List<UUID>
    fun warpsCoOwnedBy(playerId: UUID): List<UUID>
    fun grant(warpId: UUID, playerId: UUID)
    fun revoke(warpId: UUID, playerId: UUID)
    fun revokeAll(warpId: UUID)
}
