package dev.mizarc.waystonewarps.infrastructure.services.scheduling

import dev.mizarc.waystonewarps.application.services.scheduling.Task
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

/**
 * One place that knows how to run work safely on both Paper and Folia.
 *
 * Folia has no single main thread. Every block, entity and player belongs to a region with its own thread, so work
 * has to be handed to the thread that owns what it touches. Paper ships the same scheduler API and simply runs
 * everything on the main thread, so the code here is the same on both. The `runAt...` and `runFor...` helpers run the
 * work straight away when the caller is already on the right thread, so Paper behaves as it always did.
 */
class PlatformScheduler(private val plugin: Plugin) : TaskRunner {
    /** True when running on Folia. */
    val isFolia: Boolean = try {
        Class.forName("io.papermc.paper.threadedregions.RegionizedServer")
        true
    } catch (_: ClassNotFoundException) {
        false
    }

    /** Runs [task] on the global thread on the next tick. For work that touches no block, entity or player. */
    override fun runGlobal(task: () -> Unit) {
        guard { Bukkit.getGlobalRegionScheduler().execute(plugin, Runnable { task() }) }
    }

    /** Runs [task] on an async thread, off the server threads. For slow work (files, network) that touches nothing in the world. */
    override fun runAsync(task: () -> Unit) {
        guard { Bukkit.getAsyncScheduler().runNow(plugin, Consumer { task() }) }
    }

    /**
     * Repeats [task] on an async thread every [periodSeconds], first after [initialDelaySeconds]. For slow work that
     * touches nothing in the world (saving counters). The same call on Paper and Folia.
     */
    fun runAsyncTimer(initialDelaySeconds: Long, periodSeconds: Long, task: () -> Unit): Task {
        return TaskBukkit(guard {
            Bukkit.getAsyncScheduler().runAtFixedRate(
                plugin, Consumer { task() }, initialDelaySeconds.coerceAtLeast(1L), periodSeconds.coerceAtLeast(1L),
                TimeUnit.SECONDS
            )
        })
    }

    fun runGlobalLater(delayTicks: Long, task: () -> Unit): Task {
        return TaskBukkit(guard {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, Consumer { task() }, delayTicks.coerceAtLeast(1L))
        })
    }

    fun runGlobalTimer(initialDelayTicks: Long, periodTicks: Long, task: () -> Unit): Task {
        return TaskBukkit(guard {
            Bukkit.getGlobalRegionScheduler().runAtFixedRate(
                plugin, Consumer { task() }, initialDelayTicks.coerceAtLeast(1L), periodTicks.coerceAtLeast(1L)
            )
        })
    }

    /** Runs [task] on the thread that owns [location], straight away if this thread already does. */
    fun runAtLocation(location: Location, task: () -> Unit) {
        if (Bukkit.isOwnedByCurrentRegion(location)) {
            task()
            return
        }
        guard { Bukkit.getRegionScheduler().execute(plugin, location, Runnable { task() }) }
    }

    fun runAtLocationLater(location: Location, delayTicks: Long, task: () -> Unit): Task {
        return TaskBukkit(guard {
            Bukkit.getRegionScheduler().runDelayed(plugin, location, Consumer { task() }, delayTicks.coerceAtLeast(1L))
        })
    }

    /**
     * Like [runAtLocation], but on Folia it loads the chunk first when nobody owns the location yet (for example
     * right after startup). Paper loads chunks on demand, so there it behaves exactly like [runAtLocation].
     */
    fun runAtLocationLoaded(location: Location, task: () -> Unit) {
        if (!isFolia || Bukkit.isOwnedByCurrentRegion(location)) {
            runAtLocation(location, task)
            return
        }
        location.world.getChunkAtAsync(location).whenComplete { _, error ->
            if (error == null) {
                runAtLocation(location, task)
            } else {
                plugin.logger.warning("Could not load the chunk at ${location.blockX}, ${location.blockZ}: ${error.message}")
            }
        }
    }

    /** Runs [task] on the thread that owns [entity], straight away if this thread already does. */
    fun runForEntity(entity: Entity, onRetired: () -> Unit = {}, task: () -> Unit) {
        if (Bukkit.isOwnedByCurrentRegion(entity)) {
            task()
            return
        }
        guard { entity.scheduler.run(plugin, Consumer { task() }, Runnable { onRetired() }) }
    }

    fun runForEntityLater(entity: Entity, delayTicks: Long, onRetired: () -> Unit = {}, task: () -> Unit): Task {
        val scheduled = guard {
            entity.scheduler.runDelayed(plugin, Consumer { task() }, Runnable { onRetired() }, delayTicks.coerceAtLeast(1L))
        }
        // A null result means the entity is already gone, so the task will never run
        if (scheduled == null) onRetired()
        return TaskBukkit(scheduled)
    }

    /**
     * Repeats [task] on the thread that owns [entity], following it between regions and worlds. The task is
     * handed its own handle so it can cancel itself. If the entity goes away (a player logging off) [onRetired] runs.
     */
    fun runForEntityTimer(entity: Entity, initialDelayTicks: Long, periodTicks: Long,
                          onRetired: () -> Unit = {}, task: (Task) -> Unit): Task {
        val scheduled = guard {
            entity.scheduler.runAtFixedRate(
                plugin,
                Consumer { handle -> task(TaskBukkit(handle)) },
                Runnable { onRetired() },
                initialDelayTicks.coerceAtLeast(1L),
                periodTicks.coerceAtLeast(1L)
            )
        }
        if (scheduled == null) onRetired()
        return TaskBukkit(scheduled)
    }

    /** The scheduler throws if the plugin is shutting down, in which case there is nothing left to schedule. */
    private inline fun <T> guard(block: () -> T): T? {
        return try {
            block()
        } catch (_: IllegalPluginAccessException) {
            null
        }
    }
}
