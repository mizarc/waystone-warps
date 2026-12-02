package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.groups.CreateWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.CreateWarpGroupResult
import dev.mizarc.waystonewarps.application.actions.groups.DeleteWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.GetAllWarpGroups
import dev.mizarc.waystonewarps.application.actions.groups.RenameWarpGroup
import dev.mizarc.waystonewarps.application.actions.groups.RenameWarpGroupResult
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.admin.WarpGroupIconMenu
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.iconTexture
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Bedrock version of the group management menu (see WarpGroupManagementMenu). Creating and renaming use a
 * text box, and tapping a group opens its actions.
 */
internal class BedrockWarpGroupManagementMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val getAllWarpGroups: GetAllWarpGroups by inject()
    private val createWarpGroup: CreateWarpGroup by inject()
    private val renameWarpGroup: RenameWarpGroup by inject()
    private val deleteWarpGroup: DeleteWarpGroup by inject()
    private val warpRepository: WarpRepository by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    fun open() {
        val buttons = mutableListOf<BedrockForms.Button>()
        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CREATE_NAME), MenuIcons.texture("admin.groups.create")) {
            openCreateForm()
        })

        val warps = warpRepository.getAll()
        for (group in getAllWarpGroups.execute()) {
            val count = warps.count { it.groupId == group.id }
            buttons.add(BedrockForms.Button(
                "${group.name}\n§8${text(LocalizationKeys.MENU_WARP_GROUPS_ITEM_WARP_COUNT, count.toString())}",
                group.iconTexture()
            ) { openGroupActions(group, count) })
        }

        buttons.add(BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) {
            menuNavigator.goBack()
        })
        BedrockForms.menu(player, text(LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_TITLE), "", buttons)
    }

    private fun openCreateForm() {
        BedrockForms.input(
            player = player,
            title = text(LocalizationKeys.MENU_WARP_GROUP_CREATE_TITLE),
            label = text(LocalizationKeys.BEDROCK_INPUT_GROUP_NAME),
            onCancel = { open() }
        ) { input ->
            when (createWarpGroup.execute(player.uniqueId, input)) {
                CreateWarpGroupResult.SUCCESS, CreateWarpGroupResult.NAME_BLANK -> open()
                CreateWarpGroupResult.NAME_TAKEN -> {
                    player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_GROUP_RENAME_NAME_TAKEN)}")
                    openCreateForm()
                }
            }
        }
    }

    private fun openGroupActions(group: WarpGroup, warpCount: Int) {
        val buttons = listOf(
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_GROUP_RENAME), MenuIcons.texture("config.rename")) {
                openRenameForm(group, warpCount)
            },
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_GROUP_ICON), group.iconTexture()) {
                menuNavigator.openMenu(WarpGroupIconMenu(player, menuNavigator, group, localizationProvider))
            },
            BedrockForms.Button(text(LocalizationKeys.BEDROCK_GROUP_DELETE), MenuIcons.texture("bedrock.remove")) {
                BedrockForms.confirm(
                    player = player,
                    title = group.name,
                    content = text(LocalizationKeys.MENU_WARP_GROUP_MANAGEMENT_CONFIRM_DELETE, group.name, warpCount.toString()),
                    yesText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                    noText = text(LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME),
                    onNo = { openGroupActions(group, warpCount) }
                ) {
                    deleteWarpGroup.execute(group.id)
                    open()
                }
            },
            BedrockForms.Button(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), MenuIcons.texture("generic.back")) { open() }
        )
        BedrockForms.menu(player, group.name, "", buttons)
    }

    private fun openRenameForm(group: WarpGroup, warpCount: Int) {
        BedrockForms.input(
            player = player,
            title = text(LocalizationKeys.MENU_WARP_GROUP_RENAME_TITLE),
            label = text(LocalizationKeys.BEDROCK_INPUT_GROUP_NAME),
            default = group.name,
            onCancel = { openGroupActions(group, warpCount) }
        ) { input ->
            when (renameWarpGroup.execute(group.id, input)) {
                RenameWarpGroupResult.SUCCESS, RenameWarpGroupResult.NAME_BLANK, RenameWarpGroupResult.NOT_FOUND -> open()
                RenameWarpGroupResult.NAME_TAKEN -> {
                    player.sendMessage("§c${text(LocalizationKeys.MENU_WARP_GROUP_RENAME_NAME_TAKEN)}")
                    openRenameForm(group, warpCount)
                }
            }
        }
    }
}
