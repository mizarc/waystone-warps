package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import java.util.UUID

/**
 * [WaystoneStats] over the in-memory repositories and the usage counters. Pure Kotlin: everything that needs Bukkit
 * comes in as a lambda, so it is unit tested without a server.
 *
 * Nothing here does I/O: the repositories answer from memory, and the lists are rebuilt at most every
 * [SNAPSHOT_MILLIS]. A rebuild runs on whichever thread asks first; two threads rebuilding at once only waste work,
 * the result is identical.
 *
 * Limits: [limitFor] only calls [limitProvider] (permissions, Vault) on the thread [isPrimaryThread] accepts, and
 * answers [limitCached] anywhere else, so a message sent from an async task can never touch Bukkit permissions.
 *
 * @param limitProvider The player's real warp limit (`PlayerAttributeService.getWarpLimit`); `Int.MAX_VALUE` or any
 * negative number means unlimited.
 * @param defaultLimit The config `warp_limit`, used for a player whose limit was never read.
 * @param nameOf A player's name; must not fail for an unknown player. Called only for rows that are shown.
 * @param worldNameOf A world's name, or something readable when the world is not loaded.
 * @param isPrimaryThread True where reading permissions is allowed (the server thread).
 */
class WaystoneStatsService(
    private val warps: WarpRepository,
    private val discoveries: DiscoveryRepository,
    private val usage: UsageStats,
    private val limitProvider: (UUID) -> Int,
    private val defaultLimit: () -> Int,
    private val nameOf: (UUID) -> String,
    private val worldNameOf: (UUID) -> String,
    private val isPrimaryThread: () -> Boolean = { true },
    private val clock: () -> Long = { System.currentTimeMillis() }
) : WaystoneStats {

    private class WarpRow(val name: String, val ownerId: UUID, val worldId: UUID, val access: String, val teleports: Long)

    private class PlayerRow(val playerId: UUID, val count: Long)

    private class Snapshot(
        val at: Long,
        val access: Map<String, Int>,
        val topAll: List<WarpRow>,
        val topPublic: List<WarpRow>,
        val owners: List<PlayerRow>,
        val users: List<PlayerRow>
    )

    private val limits = TtlCache<UUID, Int>(LIMIT_MILLIS, LIMIT_MAX_ENTRIES, clock)
    private val names = TtlCache<UUID, String>(NAME_MILLIS, NAME_MAX_ENTRIES, clock)

    @Volatile
    private var snapshot: Snapshot? = null

    override fun ownedBy(playerId: UUID): Int = warps.getByPlayer(playerId).size

    override fun limitFor(playerId: UUID): Int {
        limits.peek(playerId)?.let { return it }
        if (!isPrimaryThread()) return limitCached(playerId)
        return limits.getOrCompute(playerId) { normalise(limitProvider(playerId)) }
    }

    override fun limitCached(playerId: UUID): Int = limits.peek(playerId) ?: normalise(defaultLimit())

    override fun remainingFor(playerId: UUID): Int {
        val limit = limitFor(playerId)
        if (limit < 0) return -1
        return maxOf(0, limit - ownedBy(playerId))
    }

    override fun discoveredBy(playerId: UUID): Int = discoveries.getByPlayer(playerId).size

    override fun teleportsBy(playerId: UUID): Long = usage.playerTeleports(playerId)

    override fun playerWarpTeleports(playerId: UUID, warpId: UUID): Long = usage.playerWarpTeleports(playerId, warpId)

    override fun lastUseBy(playerId: UUID): Long = usage.playerLastUsed(playerId)?.toEpochMilli() ?: 0L

    override fun totalWaystones(): Int = warps.getAll().size

    override fun totalTeleports(): Long = usage.totalTeleports()

    override fun countByAccess(): Map<String, Int> = current().access

    override fun topUsed(n: Int, publicOnly: Boolean): List<TopWarp> {
        val rows = if (publicOnly) current().topPublic else current().topAll
        return rows.take(n.coerceIn(0, MAX_ROWS)).map {
            TopWarp(it.name, name(it.ownerId), worldNameOf(it.worldId), it.access, it.teleports)
        }
    }

    override fun topOwners(n: Int): List<TopPlayer> =
        current().owners.take(n.coerceIn(0, MAX_ROWS)).map { TopPlayer(it.playerId, name(it.playerId), it.count) }

    override fun topUsers(n: Int): List<TopPlayer> =
        current().users.take(n.coerceIn(0, MAX_ROWS)).map { TopPlayer(it.playerId, name(it.playerId), it.count) }

    override fun mostUsedBy(playerId: UUID): String? {
        var best: String? = null
        var bestCount = 0L
        for (warp in warps.getByPlayer(playerId)) {
            val count = usage.teleportsOf(warp.id)
            // Ties go to the name that sorts first, so the answer does not flip between calls
            if (count > bestCount || (count == bestCount && count > 0 && best != null &&
                    warp.name.compareTo(best, ignoreCase = true) < 0)) {
                best = warp.name
                bestCount = count
            }
        }
        return best
    }

    private fun name(playerId: UUID): String = names.getOrCompute(playerId) { nameOf(playerId) }

    /** -1 = unlimited, for `Int.MAX_VALUE` (the permission wildcard) and for any negative value. */
    private fun normalise(limit: Int): Int = if (limit < 0 || limit == Int.MAX_VALUE) -1 else limit

    private fun current(): Snapshot {
        val now = clock()
        snapshot?.let { if (now - it.at < SNAPSHOT_MILLIS) return it }
        return build(now).also { snapshot = it }
    }

    private fun build(now: Long): Snapshot {
        val all = warps.getAll()
        val access = linkedMapOf("PRIVATE" to 0, "PUBLIC" to 0, "GLOBAL" to 0)
        val rows = ArrayList<WarpRow>()
        val ownedCounts = HashMap<UUID, Int>()
        for (warp in all) {
            access.merge(warp.accessLevel.name, 1, Int::plus)
            ownedCounts.merge(warp.playerId, 1, Int::plus)
            val count = usage.teleportsOf(warp.id)
            if (count > 0) rows += WarpRow(warp.name, warp.playerId, warp.worldId, warp.accessLevel.name, count)
        }
        val byUse = rows.sortedWith(
            compareByDescending<WarpRow> { it.teleports }.thenBy { it.name.lowercase() }.thenBy { it.ownerId }
        )
        val owners = ownedCounts.entries
            .map { PlayerRow(it.key, it.value.toLong()) }
            .sortedWith(compareByDescending<PlayerRow> { it.count }.thenBy { it.playerId })
        val users = usage.topPlayers(MAX_ROWS).map { PlayerRow(it.id, it.teleports) }
        return Snapshot(
            at = now,
            access = access,
            topAll = byUse.take(MAX_ROWS),
            topPublic = byUse.filter { it.access != "PRIVATE" }.take(MAX_ROWS),
            owners = owners.take(MAX_ROWS),
            users = users
        )
    }

    companion object {
        const val LIMIT_MILLIS = 5_000L
        const val LIMIT_MAX_ENTRIES = 512
        const val SNAPSHOT_MILLIS = 60_000L
        const val NAME_MILLIS = 300_000L
        const val NAME_MAX_ENTRIES = 1024

        /** The most rows a list holds; a larger `n` is cut to this. */
        const val MAX_ROWS = 100
    }
}
