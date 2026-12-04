package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

class IsPositionInTeleportZone(private val warpRepository: WarpRepository) {
    /**
     * True if [position] is inside the teleport zone of any waystone in [worldId].
     *
     * This runs for every fluid flow and falling block event in the world, so it must not look at the waystones one
     * by one. The zone of a waystone at C covers C-1..C+1 in x and z and C-1..C in y (see [isInTeleportZone]), so
     * the waystones that can reach [position] are exactly those standing at one of its 18 neighbouring blocks
     * (x-1..x+1, y..y+1, z-1..z+1). Each of those is one lookup by position.
     */
    fun execute(position: Position3D, worldId: UUID): Boolean {
        for (dx in -1..1) {
            for (dy in 0..1) {
                for (dz in -1..1) {
                    val center = Position3D(position.x + dx, position.y + dy, position.z + dz)
                    if (warpRepository.getByPosition(center, worldId) != null) return true
                }
            }
        }
        return false
    }

    fun isInTeleportZone(center: Position3D, target: Position3D): Boolean {
        // Calculate the boundaries of the teleport zone
        val minX = center.x - 1
        val maxX = center.x + 1
        val minY = center.y - 1
        val maxY = center.y
        val minZ = center.z - 1
        val maxZ = center.z + 1

        // Check if the target location is within the boundaries
        return target.x in minX..maxX &&
                target.y in minY..maxY &&
                target.z in minZ..maxZ
    }
}
