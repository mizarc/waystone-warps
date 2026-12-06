package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.discovery.GetWarpPlayerAccess
import dev.mizarc.waystonewarps.application.actions.discovery.RevokeDiscovery
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.actions.whitelist.ToggleWhitelist
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.PlayerSearchMenu
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import me.xdrop.fuzzywuzzy.FuzzySearch
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the player access menu (see WarpPlayerMenu). Tapping a player opens a small menu with the
 * actions that would be left and right click on Java.
 */
internal class BedrockWarpPlayerMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val getWarpPlayerAccess: GetWarpPlayerAccess by inject()
    private val getWhitelistedPlayers: GetWhitelistedPlayers by inject()
    private val listCoOwners: ListCoOwners by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val toggleWhitelist: ToggleWhitelist by inject()
    private val revokeDiscovery: RevokeDiscovery by inject()

    private var viewMode = 0 // 0 = discovered, 1 = whitelisted, 2 = online
    private var playerNameSearch = ""

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun passData(data: Any?) {
        if (data is String) playerNameSearch = data
    }

    fun open() {
        val coOwnerIds = listCoOwners.execute(warp.id)
        val granted = getCoOwnerPermissions.execute(warp.id, player.uniqueId)
        if (!PermissionHelper.canManageWhitelist(player, warp.playerId, granted)) {
            player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_PLAYER_LORE_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }

        val discovered = getWarpPlayerAccess.execute(warp.id)
        val whitelisted = getWhitelistedPlayers.execute(warp.id)

        var players: List<OfflinePlayer> = when (viewMode) {
            0 -> discovered.map { Bukkit.getOfflinePlayer(it) }
            1 -> whitelisted.map { Bukkit.getOfflinePlayer(it) }
            else -> Bukkit.getOnlinePlayers().map { it as OfflinePlayer }
        }.filter { it.uniqueId != warp.playerId }.sortedBy { it.name }

        if (playerNameSearch.isNotBlank()) {
            val names = players.mapNotNull { it.name }
            val matches = FuzzySearch.extractAll(playerNameSearch, names).filter { it.score >= 60 }
            players = matches.mapNotNull { result -> players.find { it.name == result.string } }
        }

        val buttons = mutableListOf<BedrockForms.Button>()

        // Cycle between discovered / whitelisted / online
        val viewName = when (viewMode) {
            0 -> text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_DISCOVERED)
            1 -> text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_WHITELISTED)
            else -> text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_ONLINE)
        }
        val viewIcon = when (viewMode) {
            0 -> "config.players.view_discovered"
            1 -> "config.players.view_whitelisted"
            else -> "config.players.view_online"
        }
        buttons.add(BedrockForms.Button("${text(LocalizationKeys.BEDROCK_PLAYER_VIEW)}: $viewName", MenuIcons.texture(viewIcon)) {
            viewMode = (viewMode + 1) % 3
            open()
        })

        if (playerNameSearch.isNotEmpty()) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_CLEAR_SEARCH), MenuIcons.texture("generic.clear_search")) {
                playerNameSearch = ""
                open()
            })
        } else {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_SEARCH), MenuIcons.texture("generic.search")) {
                menuNavigator.openMenu(PlayerSearchMenu(player, menuNavigator))
            })
        }

        for (listed in players) {
            val tags = mutableListOf<String>()
            if (listed.uniqueId in coOwnerIds) tags.add("§6${text(LocalizationKeys.BEDROCK_PLAYER_TAG_CO_OWNER)}")
            if (listed.uniqueId in whitelisted && listed.uniqueId !in coOwnerIds) {
                tags.add("§a${text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_PLAYER_LORE_WHITELISTED)}")
            }
            if (listed.uniqueId in discovered) tags.add("§b${text(LocalizationKeys.MENU_WARP_PLAYER_ITEM_PLAYER_LORE_DISCOVERED)}")

            val subtitle = if (tags.isEmpty()) "" else "\n${tags.joinToString("  ")}"
            buttons.add(BedrockForms.Button("${listed.name ?: "?"}$subtitle", MenuIcons.texture("bedrock.player")) {
                openPlayerActions(listed, listed.uniqueId in discovered, listed.uniqueId in coOwnerIds)
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        val content = if (playerNameSearch.isNotBlank()) "\"$playerNameSearch\"" else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_PLAYER_TITLE), content, buttons)
    }

    private fun openPlayerActions(target: OfflinePlayer, hasDiscovered: Boolean, isCoOwner: Boolean) {
        val targetName = target.name ?: "?"
        val buttons = mutableListOf<BedrockForms.Button>()

        if (isCoOwner) {
            // Co-owners always have access, there is nothing to toggle
            BedrockForms.menu(player, targetName, text(LocalizationKeys.BEDROCK_PLAYER_CO_OWNER_NOTE), listOf(
                BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) { open() }
            ))
            return
        }

        val isWhitelisted = getWhitelistedPlayers.execute(warp.id).contains(target.uniqueId)
        val whitelistKey = if (isWhitelisted) {
            LocalizationKeys.BEDROCK_PLAYER_REMOVE_WHITELIST
        } else {
            LocalizationKeys.BEDROCK_PLAYER_ADD_WHITELIST
        }
        buttons.add(BedrockForms.Button(text(whitelistKey), MenuIcons.texture("bedrock.toggle")) {
            toggleWhitelist.execute(
                editorPlayerId = player.uniqueId,
                warpId = warp.id,
                targetPlayerId = target.uniqueId,
                bypassOwnership = player.hasPermission("waystonewarps.bypass.manage_players")
            )
            open()
        })

        if (hasDiscovered) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.BEDROCK_PLAYER_REVOKE_ACCESS), MenuIcons.texture("bedrock.revoke")) {
                BedrockForms.confirm(
                    player = player,
                    title = targetName,
                    content = text(LocalizationKeys.BEDROCK_PLAYER_REVOKE_CONFIRM, targetName),
                    yesText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                    noText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME),
                    onNo = { openPlayerActions(target, hasDiscovered, isCoOwner) }
                ) {
                    revokeDiscovery.execute(target.uniqueId, warp.id)
                    open()
                }
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) { open() })
        BedrockForms.menu(player, targetName, "", buttons)
    }
}
