package dev.mizarc.waystonewarps.domain.coowner

import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.util.UUID

/**
 * A whitelist that also treats every co-owner of a warp as whitelisted.
 *
 * Co-owners must always be able to use the waystone they help manage, even when it is private. Wrapping the
 * whitelist means every existing access check (teleporting, menus, particles, interaction) honours that without
 * each of them having to know about co-owners.
 */
class CoOwnerAwareWhitelistRepository(
    private val whitelistRepository: WhitelistRepository,
    private val coOwnerRepository: CoOwnerRepository
) : WhitelistRepository {

    override fun isWhitelisted(warpId: UUID, playerId: UUID): Boolean {
        return whitelistRepository.isWhitelisted(warpId, playerId) || coOwnerRepository.isCoOwner(warpId, playerId)
    }

    override fun getByWarp(warpId: UUID): List<UUID> {
        return (whitelistRepository.getByWarp(warpId) + coOwnerRepository.coOwnersOf(warpId)).distinct()
    }

    override fun getByPlayer(playerId: UUID): List<UUID> {
        return (whitelistRepository.getByPlayer(playerId) + coOwnerRepository.warpsCoOwnedBy(playerId)).distinct()
    }

    override fun add(whitelist: Whitelist) = whitelistRepository.add(whitelist)

    override fun remove(warpId: UUID, playerId: UUID) = whitelistRepository.remove(warpId, playerId)

    override fun removeByWarp(warpId: UUID) = whitelistRepository.removeByWarp(warpId)
}
