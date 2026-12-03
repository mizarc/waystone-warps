package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.actions.cost.SkinCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID

/**
 * Changes a waystone's skin. The new skin's cost is charged first; only after the change is saved is what was paid
 * for the previous skin given back (to [execute]'s player). What was paid is stored on the waystone as `skinPaidCost`,
 * separate from the extra-waystone `paidCost`.
 *
 * A waystone still on a SELF skin with nothing recorded (its first skin, or one set before costs existed) refunds one
 * of that skin's block, which is the original swap behaviour.
 */
class UpdateWarpSkin(
    private val warpRepository: WarpRepository,
    private val structureBuilderService: StructureBuilderService,
    private val skinCatalogSource: SkinCatalogSource,
    private val paymentService: PaymentService,
    private val warpEventPublisher: WarpEventPublisher
) {
    /**
     * @param viaSlab true when applied by clicking the lodestone slab, which only allows SELF and FREE skins.
     * @param free true for creative mode: nothing is charged or refunded and nothing is recorded as paid.
     */
    fun execute(playerId: UUID, warpId: UUID, skinKey: String, viaSlab: Boolean = false,
                free: Boolean = false): UpdateWarpSkinResult {
        val warp = warpRepository.getById(warpId) ?: return UpdateWarpSkinResult.WarpNotFound
        val catalog = skinCatalogSource.catalog
        val skin = catalog.get(skinKey) ?: return UpdateWarpSkinResult.SkinNotValid
        if (skin.key == warp.block) return UpdateWarpSkinResult.Unchanged
        if (viaSlab && skin.cost.menuOnly) return UpdateWarpSkinResult.MenuOnly

        val price = if (free) null else SkinCosts.toPayment(skin.cost)
        var paid: PaymentCost? = null
        if (price != null) {
            paid = charge(playerId, skin.cost, price) ?: return UpdateWarpSkinResult.CannotAfford(skin.cost)
        }

        val oldWarp = warp.copy()
        val oldPaid = if (free) null else previousPayment(oldWarp, catalog)
        warp.block = skin.key
        warp.skinPaidCost = paid?.let { PaidCosts.encode(it) }
        try {
            warpRepository.update(warp)
        } catch (e: Exception) {
            warp.block = oldWarp.block
            warp.skinPaidCost = oldWarp.skinPaidCost
            paid?.let { paymentService.refund(playerId, it) }
            throw e
        }
        structureBuilderService.updateStructure(warp)
        warpEventPublisher.warpModified(oldWarp, warp)
        if (oldPaid != null) paymentService.refund(playerId, oldPaid)
        return UpdateWarpSkinResult.Success
    }

    /** Takes [price] and returns what was really taken, or null (taking nothing) if the player can't pay. */
    private fun charge(playerId: UUID, cost: SkinCost, price: PaymentCost): PaymentCost? {
        if (cost.type == SkinCostType.XP_POINTS) {
            return if (paymentService.chargeXpPoints(playerId, price.wholeAmount)) price else null
        }
        // Measured before the levels are taken, since what they are worth depends on the level they come from
        val xpPoints = if (price.type == CostType.XP) paymentService.xpPointsForLevels(playerId, price.wholeAmount) else null
        if (!paymentService.charge(playerId, price)) return null
        return price.copy(xpPoints = xpPoints)
    }

    private fun previousPayment(old: Warp, catalog: SkinCatalog): PaymentCost? {
        PaidCosts.decode(old.skinPaidCost)?.let { return it }
        val oldSkin = catalog.get(old.block) ?: return null
        return if (oldSkin.cost.type == SkinCostType.SELF) SkinCosts.toPayment(oldSkin.cost) else null
    }
}
