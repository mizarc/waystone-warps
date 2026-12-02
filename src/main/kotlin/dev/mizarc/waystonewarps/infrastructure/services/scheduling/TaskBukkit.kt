package dev.mizarc.waystonewarps.infrastructure.services.scheduling

import dev.mizarc.waystonewarps.application.services.scheduling.Task
import io.papermc.paper.threadedregions.scheduler.ScheduledTask

/** Wraps a Paper/Folia scheduled task. A null task means the scheduler refused it, so cancelling does nothing. */
class TaskBukkit(private val task: ScheduledTask?) : Task {
    override fun cancel() {
        task?.cancel()
    }
}
