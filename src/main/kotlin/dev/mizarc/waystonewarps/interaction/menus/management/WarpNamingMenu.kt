package dev.mizarc.waystonewarps.interaction.menus.management

import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.AnvilGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import IconMeta
import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.ExtraWarpCostResult
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.interaction.utils.CostText
import net.kyori.adventure.text.Component
import org.bukkit.inventory.ItemStack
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
    private val calculateExtraWarpCost: CalculateExtraWarpCost by inject()
    private val paymentService: PaymentService by inject()
    private val configService: ConfigService by inject()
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
        extraCostText()?.let {
            confirmItem.lore(localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_NAMING_COST_LORE, it))
        }

        val confirmGuiItem = GuiItem(confirmItem) { guiEvent ->
            create(name, iconPicker.selected, CreateWarp.ItemPayment.MENU_REQUIRED) { message, _ ->
                iconPicker.showNotice(errorItem(message))
            }
        }

        // GUI display
        thirdPane.addItem(confirmGuiItem, 0, 0)
        gui.resultComponent.addPane(Slot.fromXY(0,  0), thirdPane)
        gui.show(player)
    }

    private fun errorItem(message: String) = MenuIcons.item("generic.error").name(message)

    /** What the next waystone costs, written out, or null if it is free. */
    private fun extraCostText(): String? {
        val cost = (calculateExtraWarpCost.execute(player.uniqueId) as? ExtraWarpCostResult.Required)?.cost ?: return null
        return CostText.describe(cost, player.uniqueId, localizationProvider, paymentService)
    }

    /**
     * Tries to create the waystone and acts on the result. Returns true if it was created.
     *
     * @param onProblem Shows the player a message in whichever menu they are using. The boolean says whether
     * the player can fix it and try again.
     */
    private fun create(typedName: String, icon: ItemStack?, itemPayment: CreateWarp.ItemPayment,
                       onProblem: (String, Boolean) -> Unit): Boolean {
        fun text(key: String, vararg args: Any?) = localizationProvider.get(player.uniqueId, key, *args)
        val belowLocation = location.clone().subtract(0.0, 1.0, 0.0)
        val result = createWarp.execute(
            player.uniqueId,
            typedName,
            location.toPosition3D(),
            location.world.uid,
            location.world.getBlockAt(belowLocation).type.name,
            icon?.type?.name,
            icon?.toIconMeta() ?: IconMeta(),
            itemPayment,
            creative = player.gameMode == org.bukkit.GameMode.CREATIVE
        )

        when (result) {
            is CreateWarpResult.Success -> {
                location.world.playSound(player.location, Sound.BLOCK_VAULT_OPEN_SHUTTER, SoundCategory.BLOCKS, 1.0f, 1.0f)
                menuNavigator.openMenu(WarpManagementMenu(player, menuNavigator, result.warp))
                return true
            }
            is CreateWarpResult.LimitExceeded -> onProblem(text(LocalizationKeys.CONDITION_NAMING_LIMIT), false)
            is CreateWarpResult.WorldDisabled -> onProblem(text(LocalizationKeys.CONDITION_NAMING_WORLD_DISABLED), false)
            is CreateWarpResult.RegionDenied -> onProblem(text(LocalizationKeys.CONDITION_REGION_DENIED), false)
            is CreateWarpResult.NameAlreadyExists -> onProblem(text(LocalizationKeys.CONDITION_NAMING_EXISTING, typedName), true)
            is CreateWarpResult.NameCannotBeBlank -> onProblem(text(LocalizationKeys.CONDITION_NAMING_BLANK), true)
            is CreateWarpResult.CannotAfford -> onProblem(text(
                LocalizationKeys.CONDITION_NAMING_CANNOT_AFFORD,
                CostText.describe(result.cost, player.uniqueId, localizationProvider, paymentService)
            ), false)
            is CreateWarpResult.PaymentRequired -> {
                if (BedrockSupport.isBedrock(player)) {
                    // The item anvil is clumsy through Geyser, so Bedrock players confirm and pay from their inventory
                    BedrockForms.confirm(
                        player = player,
                        title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_COMMON_ITEM_CONFIRM_NAME),
                        content = localizationProvider.get(
                            player.uniqueId, LocalizationKeys.BEDROCK_NAMING_PAY_CONFIRM,
                            CostText.describe(result.cost, player.uniqueId, localizationProvider, paymentService)
                        ),
                        yesText = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_CONFIRMATION_ITEM_YES_NAME),
                        noText = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_CONFIRMATION_ITEM_NO_NAME)
                    ) {
                        create(typedName, icon, CreateWarp.ItemPayment.FROM_INVENTORY) { message, _ ->
                            player.sendMessage("§c$message")
                        }
                    }
                } else if (configService.isExtraWarpCostMenu()) {
                    // The player hands the items over in an anvil, which then places the waystone
                    menuNavigator.openMenu(ItemPaymentMenu(player, menuNavigator, result.cost) {
                        create(typedName, icon, CreateWarp.ItemPayment.ALREADY_COLLECTED) { message, _ ->
                            player.sendMessage(Component.text(message).color(PrimaryColourPalette.FAILED.color))
                        }
                    })
                } else {
                    return create(typedName, icon, CreateWarp.ItemPayment.FROM_INVENTORY, onProblem)
                }
            }
        }
        return false
    }

    /** Bedrock players name the new waystone in a text box instead of an anvil. */
    private fun openBedrockForm() {
        val title = localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_NAMING_TITLE)
        var label = localizationProvider.get(player.uniqueId, LocalizationKeys.BEDROCK_INPUT_WARP_NAME)
        extraCostText()?.let { label += "\n§7" + localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_NAMING_COST_LORE, it) }

        BedrockForms.input(player = player, title = title, label = label) { input ->
            create(input, null, CreateWarp.ItemPayment.MENU_REQUIRED) { message, retry ->
                player.sendMessage("§c$message")
                if (retry) openBedrockForm()
            }
        }
    }
}
