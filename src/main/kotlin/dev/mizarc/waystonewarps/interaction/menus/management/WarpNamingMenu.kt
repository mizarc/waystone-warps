package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import IconMeta
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.infrastructure.mappers.toPosition3D
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockForms
import dev.mizarc.waystonewarps.interaction.bedrock.BedrockSupport
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.IconPicker
import dev.mizarc.waystonewarps.interaction.utils.toIconMeta
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.name
import org.bukkit.Location
import org.bukkit.Sound
import org.bukkit.SoundCategory
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class WarpNamingMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val location: Location
) : Menu, KoinComponent {
    private val createWarp: CreateWarp by inject()
    private val localizationProvider: LocalizationProvider by inject()
    private var name = ""
    private var isConfirming = false

    override fun open() {
        if (BedrockSupport.isBedrock(player)) {
            openBedrockForm()
            return
        }

        val title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_NAMING_TITLE)
        val gui = AnvilGui(title)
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
            .name("", PrimaryColourPalette.INFO.color!!)
            .lore(localizationProvider.get(
                player.uniqueId,
                LocalizationKeys.MENU_WARP_NAMING_ITEM_WARP_LORE,
                location.blockX.toString(),
                location.blockY.toString(),
                location.blockZ.toString()
            ))
        val guiItem = GuiItem(lodestoneItem) { guiEvent -> guiEvent.isCancelled = true }
        firstPane.addItem(guiItem, 0, 0)
        gui.firstItemComponent.addPane(Slot.fromXY(0, 0), firstPane)

        // The middle slot takes an item to use as the icon, and also shows messages like "name already taken".
        // Redrawing the anvil resets the text box to the first item's name, so keep that in step with what was typed.
        val iconPicker = IconPicker(player) {
            lodestoneItem.name(name)
            isConfirming = true
            gui.update()
        }
        gui.secondItemComponent.addPane(Slot.fromXY(0, 0), iconPicker.pane)

        // Add confirm menu item
        val thirdPane = StaticPane(1, 1)
        val confirmItem = MenuIcons.item("generic.confirm")
            .name(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME), PrimaryColourPalette.SUCCESS.color!!)

        val confirmGuiItem = GuiItem(confirmItem) { guiEvent ->
            val belowLocation = location.clone().subtract(0.0, 1.0, 0.0)
            val chosenIcon = iconPicker.selected
            val result = createWarp.execute(
                player.uniqueId,
                name,
                location.toPosition3D(),
                location.world.uid,
                location.world.getBlockAt(belowLocation).type.name,
                chosenIcon?.type?.name,
                chosenIcon?.toIconMeta() ?: IconMeta()
            )

            when (result) {
                is CreateWarpResult.Success -> {
                    location.world.playSound(
                        player.location,
                        Sound.BLOCK_VAULT_OPEN_SHUTTER,
                        SoundCategory.BLOCKS,
                        1.0f,
                        1.0f
                    )
                    menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, result.warp))
                }
                is CreateWarpResult.LimitExceeded -> {
                    iconPicker.showNotice(errorItem(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_LIMIT)
                    ))
                }
                is CreateWarpResult.NameAlreadyExists -> {
                    iconPicker.showNotice(errorItem(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_EXISTING, name)
                    ))
                }
                is CreateWarpResult.NameCannotBeBlank -> {
                    iconPicker.showNotice(errorItem(
                        localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_BLANK)
                    ))
                }
            }
        }

        // GUI display
        thirdPane.addItem(confirmGuiItem, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0,  0), thirdPane)
        gui.show(player)
    }

    private fun errorItem(message: String) = MenuIcons.item("generic.error").name(message)

    /** Bedrock players name the new waystone in a text box instead of an anvil. */
    private fun openBedrockForm() {
        val title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_NAMING_TITLE)
        BedrockForms.input(
            player = player,
            title = title,
            label = localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_INPUT_WARP_NAME)
        ) { input ->
            val belowLocation = location.clone().subtract(0.0, 1.0, 0.0)
            val result = createWarp.execute(
                player.uniqueId,
                input,
                location.toPosition3D(),
                location.world.uid,
                location.world.getBlockAt(belowLocation).type.name
            )
            when (result) {
                is CreateWarpResult.Success -> {
                    location.world.playSound(location, Sound.BLOCK_VAULT_OPEN_SHUTTER, SoundCategory.BLOCKS, 1.0f, 1.0f)
                    menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, result.warp))
                }
                is CreateWarpResult.LimitExceeded -> player.sendMessage(
                    "§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_LIMIT)}"
                )
                is CreateWarpResult.NameAlreadyExists -> {
                    player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_EXISTING, input)}")
                    openBedrockForm()
                }
                is CreateWarpResult.NameCannotBeBlank -> {
                    player.sendMessage("§c${localizationProvider.get(player.uniqueId, LocalizationKeys.CONDITION_NAMING_BLANK)}")
                    openBedrockForm()
                }
            }
        }
    }
}
