package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.domain.warps.Warp

/**
 * Represents the possible outcomes of the CreateWarp action.
*/
sealed class CreateWarpResult {
    data class Success(val warp: Warp) : CreateWarpResult()
    data object NameAlreadyExists : CreateWarpResult()
    data object NameCannotBeBlank : CreateWarpResult()
    data object LimitExceeded : CreateWarpResult()

    /** Waystones are switched off in this world (config `disabled_worlds`). Nothing was created or charged. */
    data object WorldDisabled : CreateWarpResult()

    /** A region rule (WorldGuard flag `waystone-create`) forbids waystones here. Nothing was created or charged. */
    data object RegionDenied : CreateWarpResult()

    /** The waystone costs items, and the player has to hand them over first. Nothing was created. */
    data class PaymentRequired(val cost: PaymentCost) : CreateWarpResult()

    /** The player can't afford the cost of an extra waystone. Nothing was created or charged. */
    data class CannotAfford(val cost: PaymentCost) : CreateWarpResult()
}