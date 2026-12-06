package dev.mizarc.waystonewarps.interaction.listeners

import com.destroystokyo.paper.event.block.BlockDestroyEvent
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.world.BreakWarpBlock
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.interaction.utils.BreakPermission
import dev.mizarc.waystonewarps.interaction.utils.CostText
import dev.mizarc.waystonewarps.application.actions.world.GetWarpAtPosition
import dev.mizarc.waystonewarps.application.results.BreakWarpResult
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.infrastructure.mappers.toPosition3D
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.block.Block
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.block.BlockPistonExtendEvent
import org.bukkit.event.block.BlockPistonRetractEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.world.StructureGrowEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.*

class WaystoneDestructionListener: Listener, KoinComponent {
    private val getWarpAtPosition: GetWarpAtPosition by inject()
    private val breakWarpBlock: BreakWarpBlock by inject()
    private val refundExtraWarpCost: RefundExtraWarpCost by inject()
    private val paymentService: PaymentService by inject()
    private val localizationProvider: LocalizationProvider by inject()
    private val scheduler: SchedulerService by inject()

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onClaimHubDestroy(event: BlockBreakEvent) {
        val bottomBlockPosition = event.block.location.toPosition3D()
        val topBlockPosition = event.block.location.clone().apply { y += 1 }.toPosition3D()

        val positions = listOf(topBlockPosition, bottomBlockPosition)
        for (position in positions) {
            val existingWarp = getWarpAtPosition.execute(position, event.block.world.uid) ?: continue

            // Only the warp owner or players with bypass permission can break a waystone
            if (!BreakPermission.mayBreak(event.player.uniqueId, existingWarp.playerId, event.player.hasPermission(BreakPermission.BYPASS))) {
                event.isCancelled = true
                event.player.sendActionBar(
                    Component.text(localizationProvider.get(event.player.uniqueId, LocalizationKeys.FEEDBACK_WAYSTONE_NOT_OWNER))
                        .color(PrimaryColourPalette.FAILED.color))
                return
            }

            val result = breakWarpBlock.execute(position, event.block.world.uid, event.player.uniqueId)
            when (result) {
                is BreakWarpResult.Success -> triggerSuccess(event.player, result.warp)
                is BreakWarpResult.Breaking -> {
                    val message = localizationProvider.get(
                        event.player.uniqueId,
                        LocalizationKeys.FEEDBACK_WAYSTONE_BREAK_PROGRESS,
                        result.breaksRemaining
                    )
                    event.player.sendActionBar(
                        Component.text(message).color(TextColor.color(255, 201, 14)))
                    event.isCancelled = true
                }
                else -> continue
            }
        }
    }

    @EventHandler
    fun onBlockExplode(event: BlockExplodeEvent) {
        val blocks = explosionHandler(event.blockList())
        event.blockList().removeAll(blocks)
    }

    @EventHandler
    fun onEntityExplode(event: EntityExplodeEvent) {
        val blocks = explosionHandler(event.blockList())
        event.blockList().removeAll(blocks)
    }

    @EventHandler
    fun onPistolPush(event: BlockPistonExtendEvent) {
        for (block in event.blocks) {
            val isCurrentBlock = getWarpAtPosition.execute(block.location.toPosition3D(), event.block.world.uid) != null
            val blockAbove = event.block.world.getBlockAt(block.location.add(0.0, 1.0, 0.0)).location
            val isBlockAbove = getWarpAtPosition.execute(blockAbove.toPosition3D(), blockAbove.world.uid) != null

            if (isCurrentBlock || isBlockAbove) {
                event.isCancelled = true
            }
        }
    }

    @EventHandler
    fun onPistolPull(event: BlockPistonRetractEvent) {
        for (block in event.blocks) {
            val isCurrentBlock = getWarpAtPosition.execute(block.location.toPosition3D(), block.world.uid) != null
            val blockAbove = event.block.world.getBlockAt(block.location.add(0.0, 1.0, 0.0)).location
            val isBlockAbove = getWarpAtPosition.execute(blockAbove.toPosition3D(), blockAbove.world.uid) != null

            if (isCurrentBlock || isBlockAbove) {
                event.isCancelled = true
            }
        }
    }

    @EventHandler
    fun onBlockDestroy(event: BlockDestroyEvent) {
        val block = event.block
        val isCurrentBlock = getWarpAtPosition.execute(block.location.toPosition3D(), event.block.world.uid) != null
        val blockAbove = event.block.world.getBlockAt(block.location.add(0.0, 1.0, 0.0)).location
        val isBlockAbove = getWarpAtPosition.execute(blockAbove.toPosition3D(), blockAbove.world.uid) != null

        if (isCurrentBlock || isBlockAbove) {
            event.isCancelled = true
        }
    }

    @EventHandler
    fun onTreeGrowth(event: StructureGrowEvent) {
        for (block in event.blocks) {
            val isCurrentBlock = getWarpAtPosition.execute(block.location.toPosition3D(), block.world.uid) != null
            val blockAbove = block.world.getBlockAt(block.location.add(0.0, 1.0, 0.0)).location
            val isBlockAbove = getWarpAtPosition.execute(blockAbove.toPosition3D(), blockAbove.world.uid) != null

            if (isCurrentBlock || isBlockAbove) {
                event.isCancelled = true
            }
        }
    }

    fun explosionHandler(blocks: MutableList<Block>): List<Block> {
        val cancelledBlocks = mutableListOf<Block>()
        for (block in blocks) {
            if (getWarpAtPosition.execute(block.location.toPosition3D(), block.world.uid) != null) {
                cancelledBlocks.add(block)
            }

            val blockAbove = block.world.getBlockAt(block.location.add(0.0, 1.0, 0.0)).location
            val isBlockAbove = getWarpAtPosition.execute(blockAbove.toPosition3D(), blockAbove.world.uid)
            if (isBlockAbove != null) {
                cancelledBlocks.add(block)
            }
        }
        return cancelledBlocks
    }

    private fun triggerSuccess(player: Player, warp: Warp) {
        // Remove any move objects in player inventory
        for ((index, item) in player.inventory.withIndex()) {
            if (item == null) continue
            val itemMeta = item.itemMeta ?: continue
            val warpText = itemMeta.persistentDataContainer.get(
                NamespacedKey("waystonewarps","warp"), PersistentDataType.STRING) ?: continue
            val warpId = UUID.fromString(warpText) ?: continue
            if (warpId == warp.id) {
                if (index == 40) {
                   player.inventory.setItemInOffHand(ItemStack(Material.AIR))
                }
                else {
                    player.inventory.remove(item)
                }
            }
        }

        // Send message when the warp is broken
        val message = localizationProvider.get(
            player.uniqueId,
            LocalizationKeys.FEEDBACK_WAYSTONE_DESTROYED,
            warp.name
        )
        player.sendActionBar(
            Component.text(message)
                .color(TextColor.color(85, 255, 85)))

        refundOwner(player, warp)
    }

    /**
     * The owner gets back what an extra waystone cost, if the server pays that back, whether they broke it themselves
     * or someone with the bypass permission did. An owner who is offline is paid when they next join.
     */
    private fun refundOwner(breaker: Player, warp: Warp) {
        val ownerId = warp.playerId

        // Breaking their own waystone: this is the owner's own thread, so they can be paid straight away
        if (breaker.uniqueId == ownerId) {
            tellOwnerRefunded(ownerId, refundExtraWarpCost.execute(ownerId, warp), LocalizationKeys.FEEDBACK_WAYSTONE_REFUNDED)
            return
        }

        // Someone else broke it. An offline owner's refund is just kept for later
        if (Bukkit.getPlayer(ownerId) == null) {
            refundExtraWarpCost.execute(ownerId, warp)
            return
        }

        // The owner is online but another player's thread must not touch their inventory, so it is done on theirs.
        // If they leave first, the refund is kept for their next join instead.
        scheduler.scheduleForPlayer(ownerId, 1, onRetired = { refundExtraWarpCost.execute(ownerId, warp) }) {
            tellOwnerRefunded(ownerId, refundExtraWarpCost.execute(ownerId, warp), LocalizationKeys.FEEDBACK_WAYSTONE_REFUNDED_REMOVED)
        }
    }

    private fun tellOwnerRefunded(ownerId: UUID, refunded: PaymentCost?, key: String) {
        val cost = refunded ?: return
        val owner = Bukkit.getPlayer(ownerId) ?: return
        owner.sendMessage(Component.text(localizationProvider.get(
            ownerId,
            key,
            CostText.describe(cost, ownerId, localizationProvider, paymentService)
        )).color(TextColor.color(85, 255, 85)))
    }
}