package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import dev.mizarc.waystonewarps.application.services.WaystoneStats
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Everything the Plan tab shows, as plain numbers, text and table rows. Pure: no Plan or Bukkit imports, so it is
 * unit-tested and never loads Plan classes. Plan calls it from its own threads, so it only uses the thread-safe parts
 * of [WaystoneStats] and the **cached** limit (PROGRESS D5). The per-player-per-waystone counter (D7) is never read here.
 */
class PlanData(private val stats: WaystoneStats, private val topSize: Int = 10) {
    companion object {
        const val UNLIMITED = "unlimited"
        const val NONE = "none"
        const val NEVER = "never"
        private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)
    }

    // ----- per player -----
    fun owned(playerId: UUID): Long = stats.ownedBy(playerId).toLong()
    fun discovered(playerId: UUID): Long = stats.discoveredBy(playerId).toLong()
    fun teleports(playerId: UUID): Long = stats.teleportsBy(playerId)

    fun limitText(playerId: UUID): String {
        val limit = limit(playerId)
        return if (limit < 0) UNLIMITED else limit.toString()
    }

    fun remainingText(playerId: UUID): String {
        val limit = limit(playerId)
        return if (limit < 0) UNLIMITED else maxOf(0, limit - stats.ownedBy(playerId)).toString()
    }

    fun lastUseText(playerId: UUID): String {
        val millis = stats.lastUseBy(playerId)
        return if (millis <= 0L) NEVER else DATE.format(Instant.ofEpochMilli(millis))
    }

    fun mostUsedText(playerId: UUID): String = stats.mostUsedBy(playerId)?.takeIf { it.isNotBlank() } ?: NONE

    // ----- server -----
    fun totalWaystones(): Long = stats.totalWaystones().toLong()
    fun totalTeleports(): Long = stats.totalTeleports()
    fun privateWaystones(): Long = access("PRIVATE")
    fun publicWaystones(): Long = access("PUBLIC")
    fun globalWaystones(): Long = access("GLOBAL")

    /** Rows of: waystone, owner, world, access, teleports. PUBLIC and GLOBAL waystones only. */
    fun topUsedRows(): List<List<Any>> = stats.topUsed(topSize, publicOnly = true)
        .map { listOf(it.name, it.owner, it.world, label(it.access), it.teleports) }

    /** Rows of: player, waystones owned. */
    fun topOwnerRows(): List<List<Any>> = stats.topOwners(topSize).map { listOf(it.name, it.count) }

    /** Rows of: player, teleports. */
    fun topUserRows(): List<List<Any>> = stats.topUsers(topSize).map { listOf(it.name, it.count) }

    private fun limit(playerId: UUID): Int {
        val limit = stats.limitCached(playerId)
        return if (limit < 0 || limit == Int.MAX_VALUE) -1 else limit
    }

    private fun access(key: String): Long = (stats.countByAccess()[key] ?: 0).toLong()

    private fun label(access: String): String = access.lowercase().replaceFirstChar { it.uppercase() }
}
