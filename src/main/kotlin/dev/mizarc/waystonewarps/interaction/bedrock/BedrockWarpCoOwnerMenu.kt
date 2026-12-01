package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.CoOwnerEditor
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the co-owner menu (see WarpCoOwnerMenu).
 */
internal class BedrockWarpCoOwnerMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider,
    private val editor: CoOwnerEditor
) : KoinComponent {
    private val listCoOwners: ListCoOwners by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun open() {
        val coOwnerIds = listCoOwners.execute(warp.id)
        val buttons = mutableListOf<BedrockForms.Button>()

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_ADD_NAME), BedrockForms.Icons.EMERALD) {
            openNameForm()
        })

        for (coOwnerId in coOwnerIds.sortedBy { Bukkit.getOfflinePlayer(it).name ?: "" }) {
            val coOwnerName = Bukkit.getOfflinePlayer(coOwnerId).name ?: "?"
            buttons.add(BedrockForms.Button(
                "$coOwnerName\n§8${text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_PLAYER_LORE_REMOVE)}",
                BedrockForms.Icons.PLAYER
            ) {
                BedrockForms.confirm(
                    player = player,
                    title = text(LocalizationKeys.MENU_WARP_COOWNER_TITLE),
                    content = text(LocalizationKeys.BEDROCK_COOWNER_CONFIRM_REMOVE, coOwnerName),
                    yesText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                    noText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME),
                    onNo = { open() }
                ) {
                    editor.remove(coOwnerId)
                    open()
                }
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), BedrockForms.Icons.BACK) {
            menuNavigator.goBack()
        })

        val content = if (coOwnerIds.isEmpty()) text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_EMPTY) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_COOWNER_TITLE), content, buttons)
    }

    /** The player types the name of the person to add. Errors (unknown name, not discovered yet) are sent as messages. */
    private fun openNameForm() {
        BedrockForms.input(
            player = player,
            title = text(LocalizationKeys.MENU_WARP_COOWNER_ADD_TITLE),
            label = text(LocalizationKeys.BEDROCK_INPUT_PLAYER_NAME),
            onCancel = { open() }
        ) { typedName ->
            if (typedName.isNotBlank()) editor.addByName(typedName)
            open()
        }
    }
}
