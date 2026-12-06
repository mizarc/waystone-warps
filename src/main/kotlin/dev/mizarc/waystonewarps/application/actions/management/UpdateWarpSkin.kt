package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.actions.cost.SkinCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.PendingRefunds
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
 * for the previous skin given back. What was paid is stored on the waystone as `skinPaidCost` together with who paid,
 * separate from the extra-waystone `paidCost`. The refund goes to that player (kept until they next join if they are
 * offline), so a co-owner changing the skin doesn't receive what the owner paid.
 *
 * A waystone still on a SELF skin with nothing recorded (its first skin, or one set before costs existed) refunds one
 * of that skin's block to the player changing it, which is the original swap behaviour. A change made for free in
 * creative mode records [PaidCosts.NOTHING], so a later swap refunds nothing.
 */
class UpdateWarpSkin(
    private val warpRepository: WarpRepository,
    private val structureBuilderService: StructureBuilderService,
    private val skinCatalogSource: SkinCatalogSource,
    private val paymentService: PaymentService,
    private val warpEventPublisher: WarpEventPublisher,
    private val pendingRefunds: PendingRefunds? = null,
    private val audit: AuditLog? = null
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
        val oldPayer = PaidCosts.payerOf(oldWarp.skinPaidCost) ?: playerId
        warp.block = skin.key
        warp.skinPaidCost = if (free) PaidCosts.NOTHING else paid?.let { PaidCosts.encode(it, playerId) }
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
        audit?.record(AuditAction.SKIN, warp, playerId, "${oldWarp.block} -> ${warp.block}")
        if (oldPaid != null) refundTo(oldPayer, playerId, oldPaid)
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

    /** Pays [payer] now if they are online, otherwise keeps it for their next join (or gives it to [changer] if nothing can keep it). */
    private fun refundTo(payer: UUID, changer: UUID, cost: PaymentCost) {
        when {
            paymentService.isOnline(payer) -> paymentService.refund(payer, cost)
            pendingRefunds != null -> pendingRefunds.add(payer, cost)
            else -> paymentService.refund(changer, cost)
        }
    }

    private fun previousPayment(old: Warp, catalog: SkinCatalog): PaymentCost? {
        if (old.skinPaidCost == PaidCosts.NOTHING) return null
        PaidCosts.decode(old.skinPaidCost)?.let { return it }
        val oldSkin = catalog.get(old.block) ?: return null
        return if (oldSkin.cost.type == SkinCostType.SELF) SkinCosts.toPayment(oldSkin.cost) else null
    }
}
