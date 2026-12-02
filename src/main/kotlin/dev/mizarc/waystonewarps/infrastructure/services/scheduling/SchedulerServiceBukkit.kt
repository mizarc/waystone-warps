package dev.mizarc.waystonewarps.infrastructure.services.scheduling

import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import org.bukkit.Bukkit
import java.util.UUID

class SchedulerServiceBukkit(private val platform: PlatformScheduler): SchedulerService {
    override fun schedule(delayTicks: Long, task: () -> Unit): Task {
        return platform.runGlobalLater(delayTicks, task)
    }

    override fun scheduleForPlayer(playerId: UUID, delayTicks: Long, onRetired: () -> Unit, task: () -> Unit): Task {
        val player = Bukkit.getPlayer(playerId)
        if (player == null) {
            onRetired()
            return TaskBukkit(null)
        }
        return platform.runForEntityLater(player, delayTicks, onRetired, task)
    }
}
