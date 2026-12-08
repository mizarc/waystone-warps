package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpSkin
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.application.actions.world.GetWarpAtPosition
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.infrastructure.mappers.toPosition3D
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.SoundCategory
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.data.type.Slab
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WaystoneBaseInteractListener: Listener, KoinComponent {
    private val getWarpAtPosition: GetWarpAtPosition by inject()
    private val updateWarpSkin: UpdateWarpSkin by inject()
    private val skinCatalogSource: SkinCatalogSource by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val localizationProvider: LocalizationProvider by inject()

    @EventHandler
    fun onBaseInteract(event: PlayerInteractEvent) {
        val player: Player = event.player
        if (event.hand == EquipmentSlot.OFF_HAND) return
        val clickedBlock: Block = event.clickedBlock ?: return
        val itemInHand = event.item ?: return

        // Check for right click lodestone
        if (event.action != Action.RIGHT_CLICK_BLOCK) return

        // Check if the top face of a bottom slab was clicked
        val blockData = clickedBlock.blockData as? Slab ?: return
        if (blockData.type == Slab.Type.TOP) return
        if (event.blockFace != BlockFace.UP) return

        // Check for valid waystone above
        val blockAbove: Block = clickedBlock.getRelative(BlockFace.UP)

        // Check for existing warp
        val warp = getWarpAtPosition.execute(blockAbove.location.toPosition3D(), blockAbove.world.uid) ?: return

        // The owner, or a co-owner who was allowed to change skins
        if (warp.playerId != player.uniqueId && !getCoOwnerPermissions.execute(warp.id, player.uniqueId).has(CoOwnerPermission.SKIN)) return

        // Swap the skin if the held block is the cost of a skin that can be applied this way. The cost (one of the
        // block, taken from the player's inventory) and the refund of the old skin are handled by the action.
        val skin = skinCatalogSource.baseCatalog.selfSkinForBlock(itemInHand.type.name) ?: return
        // `skins_global_price` with a real price: skins are paid for in the menu, so the block is left alone
        if (skinCatalogSource.catalog.get(skin.key)?.cost?.menuOnly == true) return
        val result = updateWarpSkin.execute(
            player.uniqueId, warp.id, skin.key, viaSlab = true, free = player.gameMode == GameMode.CREATIVE
        )
        when (result) {
            UpdateWarpSkinResult.Success -> {
                player.swingMainHand()
                event.isCancelled = true
                val message = localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.FEEDBACK_WAYSTONE_SKIN_UPDATED
                )
                player.sendActionBar(Component.text(message)
                    .color(TextColor.color(85, 255, 85)))
                clickedBlock.world.playSound(player.location, Sound.BLOCK_VAULT_CLOSE_SHUTTER,
                    SoundCategory.BLOCKS, 1.0f, 1.0f)
            }
            UpdateWarpSkinResult.WarpNotFound -> {
                val message = localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.FEEDBACK_WAYSTONE_INVALID
                )
                player.sendActionBar(Component.text(message))
            }
            else -> {}
        }
    }

    @EventHandler
    fun onBasePlace(event: BlockPlaceEvent) {
        val blockToPlace = event.block
        val blockData = blockToPlace.blockData as? Slab ?: return
        if (blockData.type != Slab.Type.DOUBLE) return
        if (getWarpAtPosition.execute(blockToPlace.location.add(0.0, 1.0, 0.0).toPosition3D(),
                blockToPlace.world.uid) == null) return

        // Check if the placement is attempting to place a slab above the bottom slab
        if (blockToPlace.type.toString().endsWith("_SLAB")) {
            event.isCancelled = true
        }
    }
}