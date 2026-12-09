package dev.mizarc.waystonewarps.infrastructure.services.scheduling

/** The two hops the runners need: onto the global thread and onto an async thread. [PlatformScheduler] is the real one. */
interface TaskRunner {
    /** Runs [task] on the global thread on the next tick. */
    fun runGlobal(task: () -> Unit)

    /** Runs [task] on an async thread, off the server threads. */
    fun runAsync(task: () -> Unit)
}
