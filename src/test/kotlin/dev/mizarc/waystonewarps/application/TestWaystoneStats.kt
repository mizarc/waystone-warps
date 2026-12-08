package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.TopPlayer
import dev.mizarc.waystonewarps.application.services.TopWarp
import dev.mizarc.waystonewarps.application.services.WaystoneStats
import java.util.UUID

/** Settable [WaystoneStats] fake. Limits: -1 = unlimited. */
class TestWaystoneStats : WaystoneStats {
    val owned = mutableMapOf<UUID, Int>()
    val limits = mutableMapOf<UUID, Int>()
    val discovered = mutableMapOf<UUID, Int>()
    val teleports = mutableMapOf<UUID, Long>()
    val lastUse = mutableMapOf<UUID, Long>()
    val mostUsed = mutableMapOf<UUID, String>()
    val perWarp = mutableMapOf<Pair<UUID, UUID>, Long>()
    var warps = 0
    var totalTeleportCount = 0L
    var access: Map<String, Int> = emptyMap()
    var topWarps: List<TopWarp> = emptyList()
    var owners: List<TopPlayer> = emptyList()
    var users: List<TopPlayer> = emptyList()

    override fun ownedBy(playerId: UUID) = owned[playerId] ?: 0
    override fun limitFor(playerId: UUID) = limits[playerId] ?: -1
    override fun limitCached(playerId: UUID) = limitFor(playerId)
    override fun remainingFor(playerId: UUID): Int {
        val limit = limitFor(playerId)
        return if (limit < 0) -1 else maxOf(0, limit - ownedBy(playerId))
    }
    override fun discoveredBy(playerId: UUID) = discovered[playerId] ?: 0
    override fun teleportsBy(playerId: UUID) = teleports[playerId] ?: 0L
    override fun lastUseBy(playerId: UUID) = lastUse[playerId] ?: 0L
    override fun totalWaystones() = warps
    override fun totalTeleports() = totalTeleportCount
    override fun countByAccess() = access
    override fun topUsed(n: Int, publicOnly: Boolean) =
        topWarps.filter { !publicOnly || it.access != "PRIVATE" }.take(n)
    override fun topOwners(n: Int) = owners.take(n)
    override fun topUsers(n: Int) = users.take(n)
    override fun mostUsedBy(playerId: UUID): String? = mostUsed[playerId]
    override fun playerWarpTeleports(playerId: UUID, warpId: UUID) = perWarp[playerId to warpId] ?: 0L
}
