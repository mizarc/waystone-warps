package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.services.TrashNotice
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.server.ServerLoadEvent
import java.util.logging.Logger

/** Prints the trash reminder on the console once the server has finished starting. Players never see it. */
class ServerBootListener(private val trashNotice: TrashNotice, private val logger: Logger) : Listener {
    @EventHandler
    fun onServerLoad(event: ServerLoadEvent) {
        if (event.type != ServerLoadEvent.LoadType.STARTUP) return
        try {
            trashNotice.startupLines().forEach { logger.info(it) }
        } catch (e: Exception) {
            logger.warning("The trash check at startup failed: ${e.message}")
        }
    }
}
