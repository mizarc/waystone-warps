package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.domain.warps.Warp
import java.util.UUID

/** The outcome of an owner giving their own waystone to another player. */
sealed class OwnerTransferResult {
    /** [previousOwnerId] owned it before. [warp] is the waystone as it is now. */
    data class Success(val warp: Warp, val previousOwnerId: UUID) : OwnerTransferResult()

    /** `owner_transfer` is off. */
    data object Disabled : OwnerTransferResult()
    data object WarpNotFound : OwnerTransferResult()

    /** Only the owner may give a waystone away (co-owners and admins cannot use this path). */
    data object NotOwner : OwnerTransferResult()

    /** The chosen player is neither a co-owner nor someone who discovered the waystone. */
    data object NotEligible : OwnerTransferResult()
    data object SameOwner : OwnerTransferResult()

    /** The new owner already has a waystone with this name. */
    data object NameTaken : OwnerTransferResult()
}
