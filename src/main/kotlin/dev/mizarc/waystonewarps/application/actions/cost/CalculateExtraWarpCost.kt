package dev.mizarc.waystonewarps.application.actions.cost

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/** What a player would pay to place their next waystone. */
sealed class ExtraWarpCostResult {
    /** The player is under their free limit, so the next waystone costs nothing. */
    data object Free : ExtraWarpCostResult()

    /** The player can't have any more waystones. */
    data object NotAllowed : ExtraWarpCostResult()

    data class Required(val cost: PaymentCost) : ExtraWarpCostResult()
}

class CalculateExtraWarpCost(
    private val warpRepository: WarpRepository,
    private val playerAttributeService: PlayerAttributeService,
    private val configService: ConfigService
) {
    fun execute(playerId: UUID): ExtraWarpCostResult {
        val limit = playerAttributeService.getWarpLimit(playerId)
        if (limit == Int.MAX_VALUE) return ExtraWarpCostResult.Free

        val owned = warpRepository.getByPlayer(playerId).size
        if (owned < limit) return ExtraWarpCostResult.Free

        // 0 turns extra waystones off, -1 has no ceiling, anything else is the most a player can own in total
        val maximum = configService.getMaximumWarpLimit()
        if (maximum == 0 || (maximum > 0 && owned >= maximum)) return ExtraWarpCostResult.NotAllowed

        val type = configService.getExtraWarpCostType()
        val amount = ExtraWarpCosts.amountFor(
            extraIndex = owned - limit,
            start = configService.getExtraWarpCostStart(),
            increase = configService.getExtraWarpCostIncrease(),
            scaleEvery = configService.getExtraWarpCostScaleEvery(),
            mode = configService.getExtraWarpCostScaleMode(),
            type = type
        )
        if (amount <= 0.0) return ExtraWarpCostResult.Free

        return ExtraWarpCostResult.Required(PaymentCost(
            type = type,
            item = configService.getExtraWarpCostItem(),
            itemModel = configService.getExtraWarpCostItemModel().takeIf { it.isNotBlank() },
            amount = amount
        ))
    }
}
