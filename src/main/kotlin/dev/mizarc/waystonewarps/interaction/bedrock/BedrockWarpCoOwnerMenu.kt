package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.management.CoOwnerEditor
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.loreKey
import dev.mizarc.waystonewarps.interaction.utils.nameKey
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.geysermc.cumulus.form.CustomForm
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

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

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_ADD_NAME), MenuIcons.texture("config.coowners.add")) {
            openAddForm()
        })

        for (coOwnerId in coOwnerIds.sortedBy { Bukkit.getOfflinePlayer(it).name ?: "" }) {
            val coOwnerName = Bukkit.getOfflinePlayer(coOwnerId).name ?: "?"
            buttons.add(BedrockForms.Button(coOwnerName, MenuIcons.texture("bedrock.player")) {
                openCoOwner(coOwnerId, coOwnerName)
            })
        }

        if (editor.canTransfer()) {
            buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_TRANSFER_NAME), MenuIcons.texture("config.coowners.button")) {
                openTransferForm()
            })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })

        val content = if (coOwnerIds.isEmpty()) text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_EMPTY) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_COOWNER_TITLE), content, buttons)
    }

    /** What can be done with one co-owner: choose their permissions, remove them, or go back. */
    private fun openCoOwner(coOwnerId: UUID, coOwnerName: String) {
        val buttons = listOf(
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_COOWNER_BUTTON_PERMISSIONS), MenuIcons.texture("config.coowners.button")) {
                openPermissionsForm(coOwnerId, coOwnerName)
            },
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_COOWNER_BUTTON_REMOVE), MenuIcons.texture("config.coowners.add")) {
                BedrockForms.confirm(
                    player = player,
                    title = text(LocalizationKeys.MENU_WARP_COOWNER_TITLE),
                    content = text(LocalizationKeys.BEDROCK_COOWNER_CONFIRM_REMOVE, coOwnerName),
                    yesText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                    noText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME),
                    onNo = { openCoOwner(coOwnerId, coOwnerName) }
                ) {
                    editor.remove(coOwnerId)
                    open()
                }
            },
            BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
                open()
            }
        )
        BedrockForms.menu(player, coOwnerName, "", buttons)
    }

    /** One switch per permission, all applied together when the form is sent. */
    private fun openPermissionsForm(coOwnerId: UUID, coOwnerName: String) {
        val current = editor.permissionsOf(coOwnerId)
        val permissions = CoOwnerPermission.entries
        val builder = CustomForm.builder()
            .title(text(LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_TITLE, coOwnerName))
        for (permission in permissions) {
            builder.toggle("${text(permission.nameKey())}: ${text(permission.loreKey())}", current.has(permission))
        }
        val form = builder
            .validResultHandler { response ->
                var chosen = CoOwnerPermissions.NONE
                for ((index, permission) in permissions.withIndex()) {
                    chosen = chosen.withState(permission, response.asToggle(index))
                }
                BedrockForms.runSync(player) {
                    editor.setPermissions(coOwnerId, chosen)
                    openCoOwner(coOwnerId, coOwnerName)
                }
            }
            .closedOrInvalidResultHandler(Runnable { BedrockForms.runSync(player) { openCoOwner(coOwnerId, coOwnerName) } })
            .build()
        BedrockForms.send(player, form)
    }

    /**
     * The players who could be made co-owners, listed the same way as the player access menu. Only people who have
     * already discovered the waystone are listed, so a co-owner is always someone who made the trip there.
     */
    private fun openAddForm() {
        val candidates = editor.eligiblePlayers()
        val buttons = mutableListOf<BedrockForms.Button>()
        for (candidate in candidates) {
            buttons.add(BedrockForms.Button(candidate.name ?: "?", MenuIcons.texture("bedrock.player")) {
                editor.add(candidate)
                open()
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            open()
        })

        val content = if (candidates.isEmpty()) text(LocalizationKeys.MENU_WARP_COOWNER_ADD_EMPTY) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_COOWNER_ADD_TITLE), content, buttons)
    }

    /** Who can receive the waystone (co-owners and players who discovered it), then a confirmation. */
    private fun openTransferForm() {
        val candidates = editor.transferCandidates()
        val buttons = mutableListOf<BedrockForms.Button>()
        for (candidate in candidates) {
            buttons.add(BedrockForms.Button(candidate.name ?: "?", MenuIcons.texture("bedrock.player")) {
                BedrockForms.confirm(
                    player = player,
                    title = text(LocalizationKeys.MENU_WARP_TRANSFER_TITLE),
                    content = WarpNames.forBedrock(editor.transferQuestion(candidate)),
                    yesText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                    noText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME),
                    onNo = { openTransferForm() }
                ) {
                    if (editor.transfer(candidate)) {
                        // No longer the player's waystone: nothing to go back to
                        menuNavigator.clearMenuStack()
                    } else {
                        open()
                    }
                }
            })
        }
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            open()
        })

        val content = if (candidates.isEmpty()) text(LocalizationKeys.MENU_WARP_TRANSFER_EMPTY) else ""
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_TRANSFER_TITLE), content, buttons)
    }
}
