package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.domain.warps.Warp

/** The outcome of putting a deleted waystone back. */
sealed class RestoreWarpResult {
    /** [warp] is the waystone as it is now. [renamed] is true when its old name was taken and it got a new one. */
    data class Success(val warp: Warp, val renamed: Boolean) : RestoreWarpResult()

    /** Nothing in the trash has this id. */
    data object NotFound : RestoreWarpResult()

    /** Its world is not loaded or no longer exists. The entry stays in the trash. */
    data object WorldMissing : RestoreWarpResult()

    /** A waystone stands at its position already ([existing]). The entry stays in the trash. */
    data class PositionTaken(val existing: Warp) : RestoreWarpResult()

    /** A block that is not air or a lodestone ([block], its material name) stands where the waystone goes, for example a build. */
    data class SpotOccupied(val block: String) : RestoreWarpResult()

    /** Something failed while putting it back; what was done was undone and the entry stays in the trash. */
    data object Failed : RestoreWarpResult()
}
