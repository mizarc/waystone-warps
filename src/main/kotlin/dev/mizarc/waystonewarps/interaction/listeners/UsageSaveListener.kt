package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.services.UsageStatsService
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.WorldSaveEvent

/**
 * Saves the changed usage counters when a world is saved, so they reach the database about when the world data does.
 * Does nothing when no counter changed. This is only a convenience: the repeating timer and the shutdown save are what
 * guarantee the counters are saved (a Folia server may not fire this event the same way).
 */
class UsageSaveListener(
    private val usage: UsageStatsService,
    private val scheduler: PlatformScheduler
) : Listener {
    @EventHandler
    fun onWorldSave(event: WorldSaveEvent) {
        if (usage.dirtyCount() == 0) return
        // Off the server thread: with synchronous database writes the save itself would touch the database
        scheduler.runAsync { usage.flush() }
    }
}
