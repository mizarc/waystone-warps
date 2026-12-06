package dev.mizarc.waystonewarps.interaction.menus.management

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.gui.type.ChestGui
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import com.github.stefvanschie.inventoryframework.pane.util.Slot
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.Menu
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import dev.mizarc.waystonewarps.interaction.utils.MenuIcons
import dev.mizarc.waystonewarps.interaction.utils.SkinIcons
import dev.mizarc.waystonewarps.interaction.utils.applyIconMeta
import dev.mizarc.waystonewarps.interaction.utils.createHead
import dev.mizarc.waystonewarps.interaction.utils.iconMaterial
import dev.mizarc.waystonewarps.interaction.utils.lore
import dev.mizarc.waystonewarps.interaction.utils.loreKey
import dev.mizarc.waystonewarps.interaction.utils.name
import dev.mizarc.waystonewarps.interaction.utils.nameKey
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.inventory.ItemStack
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

/**
 * Lets the owner choose what one co-owner may do on a waystone: one button per permission, green when allowed and
 * red when not, and a button to remove the co-owner. (Bedrock players get a form instead, see
 * `BedrockWarpCoOwnerMenu`.)
 */
class WarpCoOwnerPermissionsMenu(
    private val player: Player,
    private val menuNavigator: MenuNavigator,
    private val warp: Warp,
    private val localizationProvider: LocalizationProvider,
    private val editor: CoOwnerEditor,
    private val coOwnerId: UUID
) : Menu, KoinComponent {
    private val listCoOwners: ListCoOwners by inject()
    private val skinCatalogSource: SkinCatalogSource by inject()

    private fun text(key: String, vararg args: Any?): String = localizationProvider.get(player.uniqueId, key, *args)

    override fun open() {
        if (!editor.canManage() || coOwnerId !in listCoOwners.execute(warp.id)) {
            // Not allowed, or they stopped being a co-owner in the meantime
            menuNavigator.goBack()
            return
        }

        val coOwner = Bukkit.getOfflinePlayer(coOwnerId)
        val coOwnerName = coOwner.name ?: "?"
        val gui = ChestGui(3, text(LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_TITLE, coOwnerName))
        gui.setOnTopClick { guiEvent -> guiEvent.isCancelled = true }
        gui.setOnBottomClick { guiEvent -> if (guiEvent.click == ClickType.SHIFT_LEFT ||
            guiEvent.click == ClickType.SHIFT_RIGHT) guiEvent.isCancelled = true }

        val pane = StaticPane(9, 3)
        gui.addPane(Slot.fromXY(0, 0), pane)

        // Controls: back, who this is, remove
        val backItem = MenuIcons.item("generic.back")
            .name(text(LocalizationKeys.MENU_COMMON_ITEM_BACK_NAME), PrimaryColourPalette.CANCELLED.color!!)
        pane.addItem(GuiItem(backItem) { menuNavigator.goBack() }, 0, 0)

        pane.addItem(GuiItem(createHead(coOwner).name(coOwnerName)), 4, 0)

        val removeItem = MenuIcons.item("config.coowners.add")
            .name(text(LocalizationKeys.BEDROCK_COOWNER_BUTTON_REMOVE), PrimaryColourPalette.CANCELLED.color!!)
            .lore(text(LocalizationKeys.MENU_WARP_COOWNER_ITEM_PLAYER_LORE_REMOVE))
        pane.addItem(GuiItem(removeItem) {
            editor.remove(coOwnerId)
            menuNavigator.goBack()
        }, 8, 0)

        // One button per permission
        val granted = editor.permissionsOf(coOwnerId)
        for ((index, permission) in CoOwnerPermission.entries.withIndex()) {
            val allowed = granted.has(permission)
            val color = if (allowed) PrimaryColourPalette.SUCCESS.color!! else PrimaryColourPalette.CANCELLED.color!!
            val stateKey = if (allowed) LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_ALLOWED
                else LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_DENIED
            val item = iconFor(permission)
                .name("${text(permission.nameKey())}: ${text(stateKey)}", color)
                .lore(text(permission.loreKey()), text(LocalizationKeys.MENU_WARP_COOWNER_PERMISSIONS_HINT))
            pane.addItem(GuiItem(item) {
                editor.toggle(coOwnerId, permission)
                open()
            }, 1 + index, 1)
        }

        gui.show(player)
    }

    /** The icons the management menu uses for the same things, so a button looks like what it controls. */
    private fun iconFor(permission: CoOwnerPermission): ItemStack = when (permission) {
        CoOwnerPermission.ACCESS -> MenuIcons.item("config.access.public")
        CoOwnerPermission.PLAYERS -> MenuIcons.item("config.players.button")
        CoOwnerPermission.RENAME -> MenuIcons.item("config.rename")
        CoOwnerPermission.ICON -> ItemStack(warp.iconMaterial()).applyIconMeta(warp.iconMeta)
        CoOwnerPermission.SKIN -> ItemStack(SkinIcons.material(skinCatalogSource.catalog, warp.block))
        CoOwnerPermission.GROUP -> MenuIcons.item("config.group")
        CoOwnerPermission.MOVE -> MenuIcons.item("config.move")
    }
}
