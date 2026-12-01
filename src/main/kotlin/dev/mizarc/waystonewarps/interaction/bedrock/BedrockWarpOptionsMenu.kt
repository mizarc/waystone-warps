package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.discovery.IsPlayerFavouriteWarp
import dev.mizarc.waystonewarps.application.actions.discovery.RevokeDiscovery
import dev.mizarc.waystonewarps.application.actions.discovery.ToggleFavouriteDiscovery
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.infrastructure.mappers.toLocation
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.common.ConfirmationMenu
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.CompassMeta
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the waystone options menu (see WarpOptionsMenu). Bedrock has no right click, so this is
 * also where a player teleports to the waystone they tapped in the list.
 */
internal class BedrockWarpOptionsMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val revokeDiscovery: RevokeDiscovery by inject()
    private val isPlayerFavouriteWarp: IsPlayerFavouriteWarp by inject()
    private val toggleFavouriteDiscovery: ToggleFavouriteDiscovery by inject()

    private val access = BedrockWarpAccess(player, localizationProvider)

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun open() {
        val usability = access.check(warp)
        val buttons = mutableListOf<BedrockForms.Button>()
        val content = mutableListOf<String>()

        // Where and whose the waystone is
        content.add(text(LocalizationKeys.BEDROCK_OPTIONS_OWNER, Bukkit.getOfflinePlayer(warp.playerId).name ?: "?"))
        content.add(text(LocalizationKeys.BEDROCK_OPTIONS_LOCATION, access.locationText(warp)))
        access.costLine(warp)?.let { content.add("§a$it") }
        access.unusableReason(usability)?.let { content.add("§c$it") }

        if (usability.canTeleport) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.BEDROCK_OPTIONS_TELEPORT), BedrockForms.Icons.TELEPORT) {
                access.teleport(warp)
            })
        }

        // Pointing a compass needs one in the main hand, the same as the Java menu
        if (player.inventory.itemInMainHand.type == Material.COMPASS) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_OPTIONS_ITEM_LOCATE_NAME), BedrockForms.Icons.COMPASS) {
                givePlayerLodestoneCompass()
                open()
            })
        } else {
            content.add("§8${text(LocalizationKeys.MENU_WARP_OPTIONS_ITEM_NO_COMPASS_LORE)}")
        }

        val favouriteKey = if (isPlayerFavouriteWarp.execute(player.uniqueId, warp.id)) {
            LocalizationKeys.MENU_WARP_OPTIONS_ITEM_UNFAVOURITE_NAME
        } else {
            LocalizationKeys.MENU_WARP_OPTIONS_ITEM_FAVOURITE_NAME
        }
        buttons.add(BedrockForms.Button(text(favouriteKey), BedrockForms.Icons.FAVOURITE) {
            toggleFavouriteDiscovery.execute(player.uniqueId, warp.id)
            open()
        })

        // Owners can't remove their own waystone from their list, everyone else can
        if (warp.playerId != player.uniqueId) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_OPTIONS_ITEM_DELETE_NAME), BedrockForms.Icons.DELETE) {
                val confirmMessage = text(LocalizationKeys.MENU_WARP_OPTIONS_CONFIRM_DELETE, WarpNames.forBedrock(warp.name))
                menuNavigator.openMenu(ConfirmationMenu(menuNavigator, player, confirmMessage) {
                    revokeDiscovery.execute(player.uniqueId, warp.id)
                    menuNavigator.goBack()
                })
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), BedrockForms.Icons.BACK) {
            menuNavigator.goBack()
        })

        BedrockForms.menu(player, WarpNames.forBedrock(warp.name), content.joinToString("\n"), buttons)
    }

    private fun givePlayerLodestoneCompass() {
        val world = Bukkit.getWorld(warp.worldId) ?: return
        if (player.inventory.itemInMainHand.type != Material.COMPASS) return

        val compass = ItemStack(Material.COMPASS)
        val meta = compass.itemMeta as CompassMeta
        meta.lodestone = warp.position.toLocation(world)
        meta.isLodestoneTracked = false
        compass.itemMeta = meta
        player.inventory.setItemInMainHand(compass)
    }
}
