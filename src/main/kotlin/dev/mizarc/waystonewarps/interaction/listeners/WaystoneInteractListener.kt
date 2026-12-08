package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverWarp
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.actions.world.GetWarpAtPosition
import dev.mizarc.waystonewarps.application.actions.world.IsValidWarpBase
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.mappers.toPosition3D
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.WarpManagementMenu
import dev.mizarc.waystonewarps.interaction.menus.management.WarpNamingMenu
import dev.mizarc.waystonewarps.interaction.menus.use.WarpMenu
import dev.mizarc.waystonewarps.interaction.messaging.AccentColourPalette
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.SoundCategory
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import dev.mizarc.waystonewarps.application.services.RegionFlag
import dev.mizarc.waystonewarps.application.services.RegionRules
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WaystoneInteractListener(private val configService: ConfigService): Listener, KoinComponent {
    private val getWarpAtPosition: GetWarpAtPosition by inject()
    private val discoverWarp: DiscoverWarp by inject()
    private val regionRules: RegionRules by inject()
    private val getWhitelistedPlayers: GetWhitelistedPlayers by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val isValidWarpBase: IsValidWarpBase by inject()
    private val localizationProvider: LocalizationProvider by inject()
    private val warpEventPublisher: WarpEventPublisher by inject()

    private val openOtherMenuPermission = "waystonewarps.bypass.open_menu"

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    fun onLodestoneInteract(event: PlayerInteractEvent) {
        val player: Player = event.player
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        if (event.hand == EquipmentSlot.OFF_HAND) return
        val clickedBlock: Block = event.clickedBlock ?: return

        // Check for holding compass
        val itemInHand = event.player.inventory.itemInMainHand
        if (itemInHand.type == Material.COMPASS) return

        // Check for existing warp
        val warp = getWarpAtPosition.execute(clickedBlock.location.toPosition3D(), clickedBlock.world.uid)
        val menuNavigator = MenuNavigator(player)

        // Create new warp if not found, open management menu if owner, discover otherwise
        warp?.let {
            // Check if warp is locked and alert if no access
            player.swingMainHand()
            event.isCancelled = true
            val isOwner = warp.playerId == player.uniqueId
            val isCoOwner = listCoOwners.execute(warp.id).contains(player.uniqueId)
            val canOpenOtherMenu = player.hasPermission(openOtherMenuPermission)
            val isAdminMenuOpenAttempt = !isOwner && !isCoOwner && canOpenOtherMenu && player.isSneaking

            if (warp.accessLevel == WarpAccess.PRIVATE && !isOwner && !isAdminMenuOpenAttempt
                    && !player.hasPermission("waystonewarps.bypass.private_access")
                    && !getWhitelistedPlayers.execute(warp.id).contains(player.uniqueId)) {
                player.sendActionBar(
                    Component.text(localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_WAYSTONE_PRIVATE))
                        .color(PrimaryColourPalette.FAILED.color)
                )
                return
            }
            warpEventPublisher.warpUsed(player.uniqueId, warp)

            // Set location of particle spawn
            val particleLocation = clickedBlock.location.clone()
            particleLocation.x += 0.5
            particleLocation.y += 0.5
            particleLocation.z += 0.5

            // Waystone owner or co-owner path.
            if (isOwner || isCoOwner) {
                if (configService.allowWarpsMenuViaWaystone()) {
                    if (event.player.isSneaking) {
                        menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, it))
                    } else {
                        menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider))
                    }
                } else {
                    menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, it))
                }

            // Non-owner path.
            } else {
                // Allow server admins to open the management menu.
                if (isAdminMenuOpenAttempt) {
                    menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, it))
                    return
                }

                if (configService.allowWarpsMenuViaWaystone()) {
                    menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider))
                }

                // Global warps are always accessible — no discovery needed
                if (warp.accessLevel == WarpAccess.GLOBAL) {
                    if (configService.allowWarpsMenuViaWaystone()) {
                        menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider))
                    }
                    return
                }

                // Check if player has permission to discover warps
                if (!player.hasPermission("waystonewarps.discover")) {
                    player.sendActionBar(Component.text("You don't have permission to discover warps").color(PrimaryColourPalette.FAILED.color))
                    return
                }

                // A region (WorldGuard flag waystone-discover) can forbid discovering waystones inside it
                if (!regionRules.allows(RegionFlag.DISCOVER, player.uniqueId, warp.worldId, warp.position.x, warp.position.y, warp.position.z)) {
                    player.sendActionBar(
                        Component.text(localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_REGION_DENIED))
                            .color(PrimaryColourPalette.FAILED.color)
                    )
                    return
                }

                val result = discoverWarp.execute(player.uniqueId, it.id)
                if (result) {
                    player.sendActionBar(Component.text("Warp ").color(PrimaryColourPalette.SUCCESS.color)
                        .append(Component.text(warp.name).color(AccentColourPalette.SUCCESS.color))
                        .append(Component.text( " has been discovered!").color(PrimaryColourPalette.SUCCESS.color)))
                    clickedBlock.world.spawnParticle(Particle.TOTEM_OF_UNDYING, particleLocation, 20)
                    clickedBlock.world.playSound(particleLocation, Sound.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.BLOCKS, 1.0f, 1.0f)
                } else {
                    if (configService.allowWarpsMenuViaWaystone()) {
                        menuNavigator.openMenu(WarpMenu(player, menuNavigator, localizationProvider))
                    }
                    else {
                        player.sendActionBar(Component.text("Warp ").color(PrimaryColourPalette.INFO.color)
                            .append(Component.text(warp.name).color(AccentColourPalette.INFO.color))
                            .append(Component.text( " already discovered").color(PrimaryColourPalette.INFO.color)))
                    }
                }
            }
        }

        // Check if valid warp base to create warp
        val baseBlock = clickedBlock.getRelative(BlockFace.DOWN)
        if (isValidWarpBase.execute(baseBlock.type.toString()) && clickedBlock.type == Material.LODESTONE) {
            player.swingMainHand()
            event.isCancelled = true
            val clicked = event.clickedBlock ?: return

            // Send out a fake BlockPlaceEvent for protection plugins to hook
            @Suppress("UnstableApiUsage")
            val testEvent = BlockPlaceEvent(
                clicked,
                clicked.state,
                clicked,
                ItemStack(Material.LODESTONE),
                player,
                true,
                EquipmentSlot.HAND
            )
            Bukkit.getPluginManager().callEvent(testEvent)
            if (testEvent.isCancelled) return

            if (!player.hasPermission("waystonewarps.create")) {
                player.sendActionBar(Component.text("You don't have permission to create warps").color(PrimaryColourPalette.FAILED.color))
                return
            }

            // Open the menu
            menuNavigator.openMenu(WarpNamingMenu(player, menuNavigator, clickedBlock.location))
        }
    }
}
