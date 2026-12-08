package dev.mizarc.waystonewarps.application.services

import java.time.Instant
import java.util.UUID

/** One waystone or player in a ranking. [lastUsed] is null when it was never used. */
class UsageEntry(val id: UUID, val teleports: Long, val lastUsed: Instant?)

/**
 * How often waystones are used. Counting is memory only (nothing touches the database on the teleport path); the
 * totals are saved in the background. With `usage_stats: false` every call does nothing and every answer is zero.
 *
 * Counts include waystones that were deleted since (their rows stay until the next start cleans them), so a ranking
 * should be checked against the waystones that still exist.
 */
interface UsageStats {
    /** False when the option is off, or when the saved counters could not be read at startup (nothing is saved then). */
    val enabled: Boolean

    /** Counts one teleport to [warpId] by [playerId]: bumps the waystone's counter and the player's, both at [now]. */
    fun record(warpId: UUID, playerId: UUID, now: Instant)

    fun teleportsOf(warpId: UUID): Long

    /** When the waystone was last teleported to, or null if never (or before counting began). */
    fun lastUsedOf(warpId: UUID): Instant?

    /** How many teleports the player made with waystones. */
    fun playerTeleports(playerId: UUID): Long

    fun playerLastUsed(playerId: UUID): Instant?

    /** How many teleports the player made to one waystone. 0 when off or never. */
    fun playerWarpTeleports(playerId: UUID, warpId: UUID): Long = 0

    /** The most used waystones, most first, at most [count]. */
    fun topWarps(count: Int): List<UsageEntry>

    /** The players who teleported most, most first, at most [count]. */
    fun topPlayers(count: Int): List<UsageEntry>

    /** Every teleport counted, over all players. */
    fun totalTeleports(): Long

    /** How many counters changed and are not saved yet. For the status view. */
    fun dirtyCount(): Int = 0

    /** How many waystones have a counter (one row each in the database). For the status view. */
    fun warpRows(): Int = 0

    /** How many players have a counter (one row each in the database). For the status view. */
    fun playerRows(): Int = 0
}

/** The counters when nothing is counted: used where no service is given (tests, a disabled feature). */
object NoUsageStats : UsageStats {
    override val enabled: Boolean = false
    override fun record(warpId: UUID, playerId: UUID, now: Instant) {}
    override fun teleportsOf(warpId: UUID): Long = 0
    override fun lastUsedOf(warpId: UUID): Instant? = null
    override fun playerTeleports(playerId: UUID): Long = 0
    override fun playerLastUsed(playerId: UUID): Instant? = null
    override fun topWarps(count: Int): List<UsageEntry> = emptyList()
    override fun topPlayers(count: Int): List<UsageEntry> = emptyList()
    override fun totalTeleports(): Long = 0
}
