package dev.mizarc.waystonewarps.application.services

import java.util.UUID

/**
 * Pure resolver for `%waystones_<params>%` placeholders. No Bukkit/PAPI imports.
 * Unknown params return null; player params with a null playerId return "".
 */
class WaystonePlaceholders(private val stats: WaystoneStats) {

    fun resolve(playerId: UUID?, params: String): String? {
        return when (params.trim().lowercase()) {
            "total" -> stats.totalWaystones().toString()
            "total_teleports" -> stats.totalTeleports().toString()
            "owned" -> player(playerId) { stats.ownedBy(it).toString() }
            "limit" -> player(playerId) { unlimitedOr(stats.limitFor(it)) }
            "owned_remaining" -> player(playerId) { unlimitedOr(stats.remainingFor(it)) }
            "discovered" -> player(playerId) { stats.discoveredBy(it).toString() }
            "teleports" -> player(playerId) { stats.teleportsBy(it).toString() }
            "most_used" -> player(playerId) { stats.mostUsedBy(it) ?: "" }
            else -> null
        }
    }

    private fun player(playerId: UUID?, value: (UUID) -> String): String =
        if (playerId == null) "" else value(playerId)

    // -1 (or any negative / Int.MAX_VALUE) means unlimited.
    private fun unlimitedOr(n: Int): String =
        if (n < 0 || n == Int.MAX_VALUE) "unlimited" else n.toString()
}
