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
    private val discoverWarp: DiscoverWarp,
    /** A region rule (WorldGuard `waystone-discover`) can forbid it for a waystone. Pass by name. */
    private val canDiscover: (playerId: UUID, warp: Warp) -> Boolean = { _, _ -> true }
) {
    /** The waystones discovered by this call (not ones the player already knew). Empty when [radius] is 0 or less. */
    fun execute(playerId: UUID, point: WorldPoint, radius: Int, hasPrivateBypass: Boolean): List<Warp> {
        if (radius <= 0) return emptyList()
        val found = ArrayList<Warp>()
        // Only the chunks the radius box touches can hold a waystone in range
        val minChunkX = Math.floorDiv(Math.floor(point.x - radius).toInt(), 16)
        val maxChunkX = Math.floorDiv(Math.floor(point.x + radius).toInt(), 16)
        val minChunkZ = Math.floorDiv(Math.floor(point.z - radius).toInt(), 16)
        val maxChunkZ = Math.floorDiv(Math.floor(point.z + radius).toInt(), 16)
        val candidates = ArrayList<Warp>()
        for (chunkX in minChunkX..maxChunkX) {
            for (chunkZ in minChunkZ..maxChunkZ) {
                candidates += warpRepository.getByChunk(point.worldId, chunkX, chunkZ)
            }
        }
        for (warp in candidates) {
            if (warp.playerId == playerId || warp.accessLevel == WarpAccess.GLOBAL) continue
            val distance = distanceInBlocks(warp, point) ?: continue
            if (distance > radius) continue
            if (coOwnerRepository.isCoOwner(warp.id, playerId)) continue
            if (warp.accessLevel == WarpAccess.PRIVATE && !hasPrivateBypass &&
                !whitelistRepository.isWhitelisted(warp.id, playerId)) continue
            if (discoveryRepository.getByWarpAndPlayer(warp.id, playerId) != null) continue
            if (!canDiscover(playerId, warp)) continue
            if (discoverWarp.execute(playerId, warp.id)) found += warp
        }
        return found
    }
}
