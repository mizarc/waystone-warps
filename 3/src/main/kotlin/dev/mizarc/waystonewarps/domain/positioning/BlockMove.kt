package dev.mizarc.waystonewarps.domain.positioning

/** Tells whether something that moved from one position to another ended up in a different block. */
object BlockMove {
    /** True when the block (the whole-number part of each coordinate, rounded down) differs between the two spots. */
    fun changed(fromX: Double, fromY: Double, fromZ: Double, toX: Double, toY: Double, toZ: Double): Boolean {
        return Math.floor(fromX) != Math.floor(toX) ||
                Math.floor(fromY) != Math.floor(toY) ||
                Math.floor(fromZ) != Math.floor(toZ)
    }
}
