package dev.mizarc.waystonewarps.application.results

import dev.mizarc.waystonewarps.domain.skins.SkinCost

sealed class UpdateWarpSkinResult {
    data object Success : UpdateWarpSkinResult()
    data object WarpNotFound : UpdateWarpSkinResult()
    data object SkinNotValid : UpdateWarpSkinResult()
    data object Unchanged : UpdateWarpSkinResult()

    /** The skin costs something that can only be paid from the menu, so the lodestone slab cannot apply it. */
    data object MenuOnly : UpdateWarpSkinResult()
    data class CannotAfford(val cost: SkinCost) : UpdateWarpSkinResult()
}
