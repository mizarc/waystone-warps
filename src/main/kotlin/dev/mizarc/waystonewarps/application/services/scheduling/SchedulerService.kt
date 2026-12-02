package dev.mizarc.waystonewarps.application.services.scheduling

import java.util.UUID

/**
 * Schedules an event to run after an X amount of time
 */
interface SchedulerService {
    /**
     * Runs [task] after [delayTicks] on the server's global thread. Only for work that doesn't touch a player,
     * a block or an entity.
     */
    fun schedule(delayTicks: Long, task: () -> Unit): Task

    /**
     * Runs [task] after [delayTicks] on the thread that owns the player, which is the only place their inventory,
     * location and so on can be used safely on Folia. If the player leaves first, [onRetired] runs instead.
     */
    fun scheduleForPlayer(playerId: UUID, delayTicks: Long, onRetired: () -> Unit = {}, task: () -> Unit): Task
}
