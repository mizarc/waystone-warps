package dev.mizarc.waystonewarps.application.actions.discovery

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.positioning.distanceInBlocks
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.util.UUID

/**
 * Discovers every waystone the player is standing close to. It follows the same rules as right-clicking one:
 * a player's own waystones and ones they co-own need no discovery, global waystones are open to everybody anyway,
 * and a private waystone is only discovered by someone on its whitelist (or with the private-access bypass).
 */
class DiscoverNearbyWarps(
    private val warpRepository: WarpRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val whitelistRepository: WhitelistRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val discoverWarp: DiscoverWarp
) {
    /** The waystones discovered by this call (not ones the player already knew). Empty when [radius] is 0 or less. */
    fun execute(playerId: UUID, point: WorldPoint, radius: Int, hasPrivateBypass: Boolean): List<Warp> {
        if (radius <= 0) return emptyList()
        val found = ArrayList<Warp>()
        for (warp in warpRepository.getByWorld(point.worldId)) {
            if (warp.playerId == playerId || warp.accessLevel == WarpAccess.GLOBAL) continue
            val distance = distanceInBlocks(warp, point) ?: continue
            if (distance > radius) continue
            if (coOwnerRepository.isCoOwner(warp.id, playerId)) continue
            if (warp.accessLevel == WarpAccess.PRIVATE && !hasPrivateBypass &&
                !whitelistRepository.isWhitelisted(warp.id, playerId)) continue
            if (discoveryRepository.getByWarpAndPlayer(warp.id, playerId) != null) continue
            if (discoverWarp.execute(playerId, warp.id)) found += warp
        }
        return found
    }
}
