package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.coowner.GetCoOwnerPermissions
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpIcon
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpName
import dev.mizarc.waystonewarps.application.results.UpdateWarpNameResult
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.utils.MenuThrottle
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.IconPicker
import dev.mizarc.waystonewarps.interaction.utils.PermissionHelper
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpRenamingMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider
): Menu, KoinComponent {
    private val updateWarpName: UpdateWarpName by inject()
    private val getCoOwnerPermissions: GetCoOwnerPermissions by inject()
    private val updateWarpIcon: UpdateWarpIcon by inject()
    private val configService: ConfigService by inject()

    private var name = ""
    private var isConfirming = false

    override fun open() {
        // Check if the player has permission to rename this warp
        val granted = getCoOwnerPermissions.execute(warp.id, player.uniqueId)
        val canRename = PermissionHelper.canRename(player, warp.playerId, granted)
        val canChangeIcon = PermissionHelper.canChangeIcon(player, warp.playerId, granted)
        if (!canRename) {
            player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_MANAGEMENT_COMMON_NO_PERMISSION)}")
            menuNavigator.goBack()
            return
        }

        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        // Create renaming menu
        val gui = AnvilGui(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_RENAMING_TITLE))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }
        gui.setOnNameInputChanged { newName ->
            if (!isConfirming) {
                name = newName
            } else {
                isConfirming = false
            }
        }

        // Add lodestone menu item
        val firstPane = StaticPane(1, 1)
        val lodestoneItem = MenuIcons.item("java.anvil.warp_name")
            .name(WarpNames.toTyped(warp.name))
            .lore("${warp.position.x}, ${warp.position.y}, ${warp.position.z}")
        val guiItem = GuiItem(lodestoneItem) { guiEvent -> guiEvent.isCancelled = true }
        firstPane.addItem(guiItem, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        // The middle slot takes an item to use as the new icon, and also shows error messages. Redrawing the anvil
        // resets the text box to the first item's name, so keep that in step with what was typed.
        val iconPicker = IconPicker(player) {
            if (name.isNotEmpty()) lodestoneItem.name(name)
            isConfirming = true
            gui.update()
        }
        if (canChangeIcon) gui.secondItemComponent.addPane(Slot.fromXY(0, 0), iconPicker.pane)

        // Sets the chosen icon, if there is one
        fun applyIcon() {
            val chosen = iconPicker.selected ?: return
            updateWarpIcon.execute(
                editorPlayerId = player.uniqueId,
                warpId = warp.id,
                materialName = chosen.type.name,
                iconMeta = chosen.toIconMeta(),
                bypassOwnership = player.hasPermission("waystonewarps.bypass.icon"),
            )
        }

        // Add confirm menu item.
        val thirdPane = StaticPane(1, 1)
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!)
        val confirmGuiItem = GuiItem(confirmItem) { guiEvent ->
            // Go back to edit menu if the name hasn't changed
            if (WarpNames.fromTyped(name) == warp.name) {
                applyIcon()
                menuNavigator.goBack()
                return@GuiItem
            }

            // Attempt renaming, unless the player is clicking too fast
            if (!MenuThrottle.allow(player, "rename", configService.getMenuActionCooldown(), localizationProvider)) {
                return@GuiItem
            }
            val result = updateWarpName.execute(
                warpId = warp.id,
                editorPlayerId = player.uniqueId,
                name = name,
                bypassOwnership = player.hasPermission("waystonewarps.bypass.rename"),
            )
            when (result) {
                UpdateWarpNameResult.SUCCESS -> {
                    applyIcon()
                    menuNavigator.goBack()
                }
                UpdateWarpNameResult.WARP_NOT_FOUND -> iconPicker.showNotice(
                    MenuIcons.item("generic.error").name(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_NOT_FOUND),
                        PrimaryColourPalette.FAILED.color!!
                    )
                )
                UpdateWarpNameResult.NAME_ALREADY_TAKEN -> iconPicker.showNotice(
                    MenuIcons.item("generic.error").name(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_EXISTING, name),
                        PrimaryColourPalette.FAILED.color!!
                    )
                )
                UpdateWarpNameResult.NAME_BLANK -> {
                    // Nothing was typed, so only the icon (if one was chosen) changes
                    applyIcon()
                    menuNavigator.goBack()
                }
                UpdateWarpNameResult.NOT_AUTHORIZED -> {
                    player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_NO_PERMISSION)}")
                    menuNavigator.goBack()
                }
            }
        }

        thirdPane.addItem(confirmGuiItem, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0, 0), thirdPane)
        gui.show(player)
    }

    /** Bedrock players rename the waystone in a text box instead of an anvil. */
    private fun openBedrockForm() {
        BedrockForms.input(
            player = player,
            title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_RENAMING_TITLE),
            label = localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_INPUT_WARP_NAME),
            default = WarpNames.toTyped(warp.name),
            onCancel = { menuNavigator.goBack() }
        ) { input ->
            if (WarpNames.fromTyped(input) == warp.name) {
                // Nothing changed
                menuNavigator.goBack()
            } else if (!MenuThrottle.allow(player, "rename", configService.getMenuActionCooldown(), localizationProvider)) {
                openBedrockForm()
            } else {
                val result = updateWarpName.execute(
                    warpId = warp.id,
                    editorPlayerId = player.uniqueId,
                    name = input,
                    bypassOwnership = player.hasPermission("waystonewarps.bypass.rename"),
                )
                when (result) {
                    UpdateWarpNameResult.SUCCESS -> menuNavigator.goBack()
                    UpdateWarpNameResult.NAME_BLANK -> menuNavigator.goBack()
                    UpdateWarpNameResult.WARP_NOT_FOUND -> {
                        player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_NOT_FOUND)}")
                        menuNavigator.goBack()
                    }
                    UpdateWarpNameResult.NAME_ALREADY_TAKEN -> {
                        player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_EXISTING, input)}")
                        openBedrockForm()
                    }
                    UpdateWarpNameResult.NOT_AUTHORIZED -> {
                        player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_NO_PERMISSION)}")
                        menuNavigator.goBack()
                    }
                }
            }
        }
    }
}
