package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.discovery.GetFavouritedWarpAccess
import dev.mizarc.waystonewarps.application.actions.discovery.GetPlayerWarpAccess
import dev.mizarc.waystonewarps.application.actions.discovery.ToggleFavouriteDiscovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import dev.mizarc.waystonewarps.interaction.utils.sortFavouritesFirst
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * A Bedrock-only list of every waystone the player has discovered, where tapping one adds or removes it from their
 * favourites. Java players do this with a right click, which Bedrock doesn't have.
 */
internal class BedrockWarpFavouritesMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : Menu, KoinComponent {
    private val getPlayerWarpAccess: GetPlayerWarpAccess by inject()
    private val getFavouritedWarpAccess: GetFavouritedWarpAccess by inject()
    private val toggleFavouriteDiscovery: ToggleFavouriteDiscovery by inject()
    private val discoveryRepository: DiscoveryRepository by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        val favouriteIds = getFavouritedWarpAccess.execute(player.uniqueId).map { it.id }.toSet()

        // Only waystones the player has actually discovered can be favourited
        val warps = sortFavouritesFirst(
            getPlayerWarpAccess.execute(player.uniqueId)
                .filter { discoveryRepository.getByWarpAndPlayer(it.id, player.uniqueId) != null },
            favouriteIds
        )

        val buttons = mutableListOf<BedrockForms.Button>()
        for (warp in warps) {
            val prefix = if (warp.id in favouriteIds) "§c♥ " else ""
            buttons.add(BedrockForms.Button("$prefix§r${WarpNames.forBedrock(warp.name)}", warp.iconTexture()) {
                toggleFavouriteDiscovery.execute(player.uniqueId, warp.id)
                open()
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        val content = if (warps.isEmpty()) text(LocalizationKeys.BEDROCK_WARP_NONE) else text(LocalizationKeys.BEDROCK_FAVOURITES_INSTRUCTIONS)
        BedrockForms.menu(player, text(LocalizationKeys.BEDROCK_FAVOURITES_TITLE), content, buttons)
    }
}
