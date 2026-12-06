package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID

/** The outcome of giving a waystone to another player. */
sealed class TransferWarpResult {
    /** [previousOwnerId] owned it before. [warp] is the waystone as it is now. */
    data class Success(val warp: Warp, val previousOwnerId: UUID) : TransferWarpResult()
    data object WarpNotFound : TransferWarpResult()
    data object SameOwner : TransferWarpResult()

    /** The new owner already has a waystone with this name. */
    data object NameTaken : TransferWarpResult()
}
