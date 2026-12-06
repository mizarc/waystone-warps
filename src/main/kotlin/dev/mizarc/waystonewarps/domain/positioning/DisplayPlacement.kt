package dev.mizarc.waystonewarps.domain.positioning

import kotlin.math.abs

/** Where a waystone's block displays and hologram can legitimately be. */
object DisplayPlacement {
    /**
     * True when something at ([x], [y], [z]) is close enough to the waystone block at ([blockX], [blockY], [blockZ])
     * to be one of its displays: the three block displays start one block below it and the hologram floats about a
     * block and a half above it. Anything further away that carries the waystone's tag was left behind.
     */
    fun isNearWaystone(blockX: Int, blockY: Int, blockZ: Int, x: Double, y: Double, z: Double): Boolean {
        return abs(x - (blockX + 0.5)) <= 2.0 &&
                abs(z - (blockZ + 0.5)) <= 2.0 &&
                y >= blockY - 2.0 && y <= blockY + 3.0
    }
}
