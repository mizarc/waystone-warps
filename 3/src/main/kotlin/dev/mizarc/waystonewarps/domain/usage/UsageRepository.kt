package dev.mizarc.waystonewarps.domain.usage

import java.util.UUID

/** A running total and when it last went up. [lastUsed] is epoch milliseconds, 0 when it never has. */
data class UsageCount(val teleports: Long, val lastUsed: Long)

/**
 * The counters that changed since they were last saved, as ABSOLUTE totals (not increments), so saving the same
 * snapshot twice, or late, can never count a teleport twice.
 */
class UsageSnapshot(
    val warps: Map<UUID, UsageCount>,
    val players: Map<UUID, UsageCount>,
    /** Teleport totals per (player id, waystone id) pair. */
    val pairs: Map<Pair<UUID, UUID>, Long> = emptyMap()
) {
    val isEmpty: Boolean get() = warps.isEmpty() && players.isEmpty() && pairs.isEmpty()
    val size: Int get() = warps.size + players.size + pairs.size
}

/**
 * Where the usage counters are kept: one row per waystone and one per player. Everything is read once at startup;
 * writes go to the database writer and replace the whole row, so they are safe to repeat.
 */
interface UsageRepository {
    /** Every waystone counter. Throws when a stored row cannot be read, so a bad row is never overwritten. */
    fun loadWarpUsage(): Map<UUID, UsageCount>

    /** Every player counter. Throws like [loadWarpUsage]. */
    fun loadPlayerUsage(): Map<UUID, UsageCount>

    /** Saves the absolute totals of a waystone, replacing its row. */
    fun saveWarpUsage(warpId: UUID, usage: UsageCount)

    /** Saves the absolute totals of a player, replacing their row. */
    fun savePlayerUsage(playerId: UUID, usage: UsageCount)

    /** Every (player id, waystone id) teleport total. Throws like [loadWarpUsage]. Default: none stored. */
    fun loadWarpPlayerUsage(): Map<Pair<UUID, UUID>, Long> = emptyMap()

    /** Saves the absolute total of one (player, waystone) pair, replacing its row. Default: nothing is saved. */
    fun saveWarpPlayerUsage(playerId: UUID, warpId: UUID, teleports: Long) {}
}
