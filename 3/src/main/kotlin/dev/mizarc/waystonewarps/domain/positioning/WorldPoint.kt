package dev.mizarc.waystonewarps.domain.positioning

import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID
import kotlin.math.sqrt

/** A point in a world, used as the place distances are measured from. */
class WorldPoint(val worldId: UUID, val x: Double, val y: Double, val z: Double)

/** How far the middle of the waystone is from [from] in blocks, or null when it is in another world. */
fun distanceInBlocks(warp: Warp, from: WorldPoint): Double? {
    if (warp.worldId != from.worldId) return null
    val dx = warp.position.x + 0.5 - from.x
    val dy = warp.position.y + 0.5 - from.y
    val dz = warp.position.z + 0.5 - from.z
    return sqrt(dx * dx + dy * dy + dz * dz)
}
