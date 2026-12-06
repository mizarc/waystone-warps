package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.world.AddAllDisplays
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.WorldLoadEvent

/**
 * Worlds can load after the plugin has started (Multiverse and similar create them later). The waystone structures
 * and holograms of such a world were skipped at startup, so they are set up when the world appears.
 */
class WorldLoadListener(private val addAllDisplays: AddAllDisplays): Listener {
    @EventHandler
    fun onWorldLoad(event: WorldLoadEvent) {
        addAllDisplays.execute(event.world.uid)
    }
}
