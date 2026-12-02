package dev.mizarc.waystonewarps.interaction.utils

import com.github.stefvanschie.inventoryframework.gui.GuiItem
import com.github.stefvanschie.inventoryframework.pane.StaticPane
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import dev.mizarc.waystonewarps.WaystoneWarps
import org.bukkit.plugin.java.JavaPlugin

/**
 * A one-slot pane where a player puts an item to use as an icon. The item is not taken from them, a copy is shown
 * in the slot. Clicking the slot with an empty cursor clears it.
 *
 * A menu that also needs the slot for messages (like an anvil showing "name already taken") can use [showNotice].
 * Clicking the notice dismisses it and brings back the chosen icon. [refresh] is called whenever the slot changes
 * so the menu can redraw itself.
 */
class IconPicker(private val player: Player, private val refresh: () -> Unit) {
    val pane = StaticPane(1, 1)

    /** The item the player chose, or null if they haven't chosen one. */
    var selected: ItemStack? = null
        private set

    private var showingNotice = false

    init {
        pane.setOnClick { event ->
            event.isCancelled = true
            if (showingNotice) {
                showingNotice = false
                draw()
                refresh()
                return@setOnClick
            }

            val cursor = event.cursor
            if (cursor.type == Material.AIR) {
                selected = null
            } else {
                selected = cursor.clone().also { it.amount = 1 }
                // The click is cancelled, so hand the item back to the cursor once the menu has redrawn
                // Done a tick later on the player's own thread, which Folia requires for touching their inventory
                player.scheduler.runDelayed(
                    JavaPlugin.getPlugin(WaystoneWarps::class.java), { player.setItemOnCursor(cursor) }, null, 1L
                )
            }
            draw()
            refresh()
        }
    }

    /** Shows [item] in the slot in place of the chosen icon until the player clicks it. */
    fun showNotice(item: ItemStack) {
        showingNotice = true
        pane.removeItem(0, 0)
        pane.addItem(GuiItem(item), 0, 0)
        refresh()
    }

    private fun draw() {
        pane.removeItem(0, 0)
        selected?.let { pane.addItem(GuiItem(ItemStack(it)), 0, 0) }
    }
}
