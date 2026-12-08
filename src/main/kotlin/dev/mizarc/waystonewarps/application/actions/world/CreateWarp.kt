package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import IconMeta
import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.ExtraWarpCostResult
import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.time.Instant
import java.util.*

/**
 * This action handles the validation and business logic for the creation
 * of warps.
 *
 * @property warpRepository Repository for accessing warp data.
 * @property isWorldDisabled Says whether waystones are switched off in a world. Pass it by name, since a trailing
 * lambda would bind to the last parameter.
 * @property regionAllows Says whether a region rule lets the player place a waystone at a spot (by name too).
 */
class CreateWarp(private val warpRepository: WarpRepository,
                 private val structureBuilderService: StructureBuilderService,
                 private val discoveryRepository: DiscoveryRepository,
                 private val structureParticleService: StructureParticleService,
                 private val hologramService: HologramService,
                 private val warpEventPublisher: WarpEventPublisher,
                 private val calculateExtraWarpCost: CalculateExtraWarpCost,
                 private val paymentService: PaymentService,
                 private val defaultIcon: () -> String,
                 private val defaultGroupId: () -> UUID? = { null },
                 private val audit: AuditLog? = null,
                 private val isWorldDisabled: (UUID) -> Boolean = { false },
                 private val regionAllows: (playerId: UUID, worldId: UUID, position: Position3D) -> Boolean = { _, _, _ -> true }
) {
    /** How the items of an extra waystone's cost are handled when the cost is paid in items. */
    enum class ItemPayment {
        /** Hand the items over first. The result says what is needed, and nothing is created. */
        MENU_REQUIRED,

        /** The caller has already collected the items, so none are taken from the player. */
        ALREADY_COLLECTED,

        /** Take the items straight out of the player's inventory. */
        FROM_INVENTORY
    }


    /**
     * Executes the warp creation action.
     *
     * This method checks the provided name for validity, ensures the player
     * does not exceed their warp limit, and creates the warp if all conditions
     * are met.
     *
     * @param playerId The ID of the player creating the warp.
     * @param name The name of the warp to be created.
     * @param icon The material name for the warp's icon, or null for the default icon.
     * @param itemPayment How an item cost for an extra waystone is paid. Other costs are always taken from the player.
     * @param creative True when the player placed it in creative mode. The base block was not paid for then, so the
     * waystone records that nothing was paid for its skin, and a later survival skin change refunds nothing.
     * @return A `CreateWarpResult` indicating the outcome of the operation.
     */
    fun execute(playerId: UUID, name: String, position3D: Position3D, worldId: UUID,
                baseBlock: String, icon: String? = null, iconMeta: IconMeta = IconMeta(),
                itemPayment: ItemPayment = ItemPayment.MENU_REQUIRED, creative: Boolean = false): CreateWarpResult {
        if (isWorldDisabled(worldId)) return CreateWarpResult.WorldDisabled
        if (!regionAllows(playerId, worldId, position3D)) return CreateWarpResult.RegionDenied

        // Past the free limit, waystones cost something (if the server allows them at all)
        val extraCost = when (val extra = calculateExtraWarpCost.execute(playerId)) {
            ExtraWarpCostResult.Free -> null
            ExtraWarpCostResult.NotAllowed -> return CreateWarpResult.LimitExceeded
            is ExtraWarpCostResult.Required -> extra.cost
        }

        // Players type colour codes with an ampersand, the stored name uses the real codes
        val warpName = WarpNames.fromTyped(name)
        if (WarpNames.plain(warpName).isBlank()) {
            return CreateWarpResult.NameCannotBeBlank
        }

        val existingWarp = warpRepository.getByName(playerId, warpName)
        if (existingWarp != null) {
            return CreateWarpResult.NameAlreadyExists
        }

        // Take payment now that everything else checks out, noting what was really paid so a refund can match it
        var paid: PaymentCost? = null
        var chargedHere = false
        if (extraCost != null) {
            val takenByCaller = extraCost.type == CostType.ITEM && itemPayment == ItemPayment.ALREADY_COLLECTED
            if (extraCost.type == CostType.ITEM && itemPayment == ItemPayment.MENU_REQUIRED) {
                return CreateWarpResult.PaymentRequired(extraCost)
            }
            // Measured before the levels are taken, since what they are worth depends on the level they come from
            val xpPoints = if (extraCost.type == CostType.XP) paymentService.xpPointsForLevels(playerId, extraCost.wholeAmount) else null
            if (!takenByCaller && !paymentService.charge(playerId, extraCost)) {
                return CreateWarpResult.CannotAfford(extraCost)
            }
            paid = extraCost.copy(xpPoints = xpPoints)
            // Items handed over by the caller stay the caller's responsibility; anything taken here is ours to return
            chargedHere = !takenByCaller
        }

        val newWarp = Warp(worldId, playerId, position3D, warpName, baseBlock)
        newWarp.paidCost = paid?.let { PaidCosts.encode(it) }
        if (creative) newWarp.skinPaidCost = PaidCosts.NOTHING
        newWarp.icon = icon ?: defaultIcon()
        newWarp.iconMeta = iconMeta
        // Servers can put every new waystone in a group straight away. The player can still change it in the menu
        newWarp.groupId = defaultGroupId()
        val discovery = Discovery(newWarp.id, playerId, Instant.now())

        // If anything fails after the player was charged, undo what was done and pay them back before the error goes on
        var structureStarted = false
        try {
            warpRepository.add(newWarp)
            discoveryRepository.add(discovery)
            structureStarted = true
            structureBuilderService.spawnStructure(newWarp)
            structureParticleService.spawnParticles(newWarp)
            hologramService.spawnHologram(newWarp)
        } catch (e: Exception) {
            rollBack(newWarp, playerId, structureStarted, if (chargedHere) paid else null)
            throw e
        }
        warpEventPublisher.warpCreated(newWarp)
        audit?.record(AuditAction.CREATE, newWarp, playerId)
        return CreateWarpResult.Success(newWarp)
    }

    /**
     * Undoes a waystone that failed halfway through being created. Every step is tried on its own, so one that
     * fails doesn't stop the others, and the refund is always attempted last.
     */
    private fun rollBack(warp: Warp, playerId: UUID, structureStarted: Boolean, refund: PaymentCost?) {
        runCatching { hologramService.removeHologram(warp) }
        runCatching { structureParticleService.removeParticles(warp) }
        if (structureStarted) runCatching { structureBuilderService.revertStructure(warp) }
        runCatching { discoveryRepository.remove(warp.id, playerId) }
        // Harmless when the warp never reached the database or the in-memory copy
        runCatching { warpRepository.remove(warp.id) }
        if (refund != null) runCatching { paymentService.refund(playerId, refund) }
    }
}
