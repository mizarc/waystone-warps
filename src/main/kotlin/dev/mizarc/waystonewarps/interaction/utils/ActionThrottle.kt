package dev.mizarc.waystonewarps.interaction.utils

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Lets a player repeat an action only after a pause, to stop menu click spam. Each player and action name has its own
 * timer. Nothing runs in the background: the time of the last allowed use is compared when the action is tried again.
 *
 * @param clock The current time in milliseconds, replaceable for tests.
 */
class ActionThrottle(private val clock: () -> Long = System::currentTimeMillis) {
    private val lastUse = ConcurrentHashMap<Pair<UUID, String>, Long>()

    /**
     * Returns true and starts the pause when [action] may be done now, or false when the last use was less than
     * [cooldownMillis] ago. A cooldown of 0 or less always allows it and remembers nothing.
     */
    fun tryAcquire(playerId: UUID, action: String, cooldownMillis: Long): Boolean {
        if (cooldownMillis <= 0L) return true
        val now = clock()
        // Old entries are dropped now and then so the map cannot grow forever
        if (lastUse.size > 2000) lastUse.entries.removeIf { now - it.value > 3_600_000L }
        var allowed = false
        lastUse.compute(playerId to action) { _, previous ->
            if (previous == null || now - previous >= cooldownMillis) {
                allowed = true
                now
            } else {
                previous
            }
        }
        return allowed
    }
}
