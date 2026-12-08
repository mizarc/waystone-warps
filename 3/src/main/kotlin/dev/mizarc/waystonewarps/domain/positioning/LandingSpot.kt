package dev.mizarc.waystonewarps.domain.positioning

/**
 * Picks where a player lands beside a waystone. The waystone has eight neighbouring columns; the player stands in one
 * of them (feet and head, two blocks tall) on top of the platform. This is pure logic: the server side only has to
 * describe what is in each column, and this decides which one to use.
 *
 * The column in the direction the player is facing is the first choice, as it always was. A column that needs nothing
 * broken beats one that needs blocks cleared, and a column that holds something that must never be broken (a chest,
 * bedrock) is never picked.
 */
object LandingSpot {
    /** What is in one of the two blocks the player would occupy. */
    enum class Cell {
        /** Nothing in the way (air, water, a carpet, a flower). Nothing needs to be broken. */
        FREE,

        /** Something solid, but safe to break to make room. */
        CLEARABLE,

        /** Something that must not be broken (a container, an unbreakable block) and that the player cannot stand in. */
        BLOCKED
    }

    /** The feet block, the head block, and whether there is (or will be) something solid to stand on. */
    data class Candidate(val feet: Cell, val head: Cell, val floorOk: Boolean)

    /** The worst of several cells: BLOCKED beats CLEARABLE beats FREE. Used when a tall mount needs a taller column. */
    fun worst(cells: List<Cell>): Cell = cells.maxByOrNull { it.ordinal } ?: Cell.FREE

    /** The eight neighbours as (dx, dz), clockwise, in the order facing south, south-east, east and so on. */
    private val ring = listOf(
        Pair(0, 1), Pair(-1, 1), Pair(-1, 0), Pair(-1, -1), Pair(0, -1), Pair(1, -1), Pair(1, 0), Pair(1, 1)
    )

    /** The column the player would land in if nothing were in the way. */
    fun preferred(playerYaw: Float): Pair<Int, Int> {
        return if (playerYaw >= -22.5 && playerYaw < 22.5) ring[0]       // south
        else if (playerYaw >= 22.5 && playerYaw < 67.5) ring[1]          // south east
        else if (playerYaw >= 67.5 && playerYaw < 112.5) ring[2]         // east
        else if (playerYaw >= 112.5 && playerYaw < 157.5) ring[3]        // north east
        else if (playerYaw >= 157.5 || playerYaw < -157.5) ring[4]       // north
        else if (playerYaw >= -157.5 && playerYaw < -112.5) ring[5]      // north west
        else if (playerYaw >= -112.5 && playerYaw < -67.5) ring[6]       // west
        else ring[7]                                                      // south west
    }

    /** All eight columns, nearest to the facing direction first (then alternating left and right of it). */
    fun order(playerYaw: Float): List<Pair<Int, Int>> {
        val start = ring.indexOf(preferred(playerYaw))
        val result = mutableListOf(ring[start])
        for (step in 1..3) {
            result += ring[(start + step) % ring.size]
            result += ring[(start - step + ring.size) % ring.size]
        }
        result += ring[(start + 4) % ring.size]
        return result
    }

    /**
     * Chooses the best column, or null when every one is blocked.
     *
     * @param probe Describes the column at the given (dx, dz) offset from the waystone.
     */
    fun choose(playerYaw: Float, probe: (dx: Int, dz: Int) -> Candidate): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestScore = Int.MAX_VALUE
        for ((dx, dz) in order(playerYaw)) {
            val candidate = probe(dx, dz)
            if (candidate.feet == Cell.BLOCKED || candidate.head == Cell.BLOCKED) continue
            val score = score(candidate)
            // Strictly better only, so the first column in facing order wins a tie
            if (score < bestScore) {
                best = Pair(dx, dz)
                bestScore = score
            }
        }
        return best
    }

    /** Lower is better: no floor is worse than breaking both blocks. */
    private fun score(candidate: Candidate): Int {
        var score = if (candidate.floorOk) 0 else 4
        if (candidate.feet == Cell.CLEARABLE) score++
        if (candidate.head == Cell.CLEARABLE) score++
        return score
    }
}
