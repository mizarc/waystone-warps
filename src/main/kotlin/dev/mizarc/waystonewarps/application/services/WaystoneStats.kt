package dev.mizarc.waystonewarps.application.services

import java.util.UUID

/** One row of a "most used waystones" list. Plain values only, never a `Warp`. */
class TopWarp(val name: String, val owner: String, val world: String, val access: String, val teleports: Long)

/** One row of a player list; [count] is waystones owned or teleports, depending on the list. */
class TopPlayer(val playerId: UUID, val name: String, val count: Long)

/**
 * Read-only numbers about waystones for PlaceholderAPI and Plan. Every call is O(1) or served from a short cache,
 * does no I/O and mutates nothing. Safe to call from any thread unless noted.
 */
interface WaystoneStats {
    fun ownedBy(playerId: UUID): Int

    /** Warp limit, -1 = unlimited. Reads permissions, so call it on the server/region thread. Cached 5 s. */
    fun limitFor(playerId: UUID): Int

    /** Cached limit, else the config default. Never calls Bukkit: safe on any thread (Plan). */
    fun limitCached(playerId: UUID): Int

    /** -1 when unlimited, else `max(0, limit - owned)`. */
    fun remainingFor(playerId: UUID): Int

    fun discoveredBy(playerId: UUID): Int
    fun teleportsBy(playerId: UUID): Long

    /** Epoch milliseconds of the player's last teleport, 0 = never. */
    fun lastUseBy(playerId: UUID): Long
    fun totalWaystones(): Int
    fun totalTeleports(): Long

    /** Waystones per access level, keys PRIVATE/PUBLIC/GLOBAL. 60 s snapshot. */
    fun countByAccess(): Map<String, Int>

    /** Most used waystones (60 s snapshot). [publicOnly] keeps PUBLIC and GLOBAL ones. */
    fun topUsed(n: Int, publicOnly: Boolean = false): List<TopWarp>

    /** Players owning most waystones; count = waystones. */
    fun topOwners(n: Int): List<TopPlayer>

    /** Players teleporting most; count = teleports. */
    fun topUsers(n: Int): List<TopPlayer>

    /** Name of the waystone the player OWNS with most teleports; null when none or 0. */
    fun mostUsedBy(playerId: UUID): String?

    /** How often [playerId] teleported to [warpId] (per-player-per-waystone counter, see PROGRESS D7). 0 until measured. */
    fun playerWarpTeleports(playerId: UUID, warpId: UUID): Long = 0
}

/** Stats with everything zero/empty. */
object NoWaystoneStats : WaystoneStats {
    override fun ownedBy(playerId: UUID) = 0
    override fun limitFor(playerId: UUID) = -1
    override fun limitCached(playerId: UUID) = -1
    override fun remainingFor(playerId: UUID) = -1
    override fun discoveredBy(playerId: UUID) = 0
    override fun teleportsBy(playerId: UUID) = 0L
    override fun lastUseBy(playerId: UUID) = 0L
    override fun totalWaystones() = 0
    override fun totalTeleports() = 0L
    override fun countByAccess(): Map<String, Int> = emptyMap()
    override fun topUsed(n: Int, publicOnly: Boolean): List<TopWarp> = emptyList()
    override fun topOwners(n: Int): List<TopPlayer> = emptyList()
    override fun topUsers(n: Int): List<TopPlayer> = emptyList()
    override fun mostUsedBy(playerId: UUID): String? = null
}
