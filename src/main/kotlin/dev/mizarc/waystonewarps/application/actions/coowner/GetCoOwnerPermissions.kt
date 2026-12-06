package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import java.util.UUID

/** What a player may do on a waystone as a co-owner. [CoOwnerPermissions.NONE] for anyone who is not one. */
class GetCoOwnerPermissions(private val coOwnerRepository: CoOwnerRepository) {
    fun execute(warpId: UUID, playerId: UUID): CoOwnerPermissions = coOwnerRepository.permissionsOf(warpId, playerId)
}
