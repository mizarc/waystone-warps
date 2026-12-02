package dev.mizarc.waystonewarps.application.actions.cost

import kotlin.math.sqrt

/** The maths for what a teleport costs by distance. */
object TeleportDistanceCost {
    /**
     * The distance between two points in overworld-equivalent blocks. Each point's X and Z are multiplied by the scale
     * of the dimension it is in (1 for the overworld) before the distance is taken, so 1000 blocks in a nether that
     * scales by 8 count as 8000.
     */
    fun distance(fromX: Double, fromZ: Double, fromScale: Double, toX: Double, toZ: Double, toScale: Double): Double {
        val dx = fromX * fromScale - toX * toScale
        val dz = fromZ * fromScale - toZ * toScale
        return sqrt(dx * dx + dz * dz)
    }

    /**
     * The cost for a [distance], rounded to the nearest whole number. It starts at [min] and rises along a square-root
     * curve until [scaleDistance] is reached, where it becomes [max].
     */
    fun cost(distance: Double, min: Int, max: Int, scaleDistance: Double): Int {
        val high = maxOf(min, max)
        if (scaleDistance <= 0.0) return high
        val ratio = sqrt(distance / scaleDistance).coerceIn(0.0, 1.0)
        return Math.round(min + (high - min) * ratio).toInt().coerceIn(min, high)
    }
}
