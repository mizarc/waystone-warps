package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import java.util.UUID

class ListCoOwners(private val coOwnerRepository: CoOwnerRepository) {
    fun execute(warpId: UUID): List<UUID> = coOwnerRepository.coOwnersOf(warpId)
}
