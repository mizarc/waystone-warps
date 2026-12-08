package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldguard.WorldGuard
import com.sk89q.worldguard.bukkit.WorldGuardPlugin
import dev.mizarc.waystonewarps.application.services.RegionFlag
import dev.mizarc.waystonewarps.application.services.RegionRules
import org.bukkit.Bukkit
import org.bukkit.Location
import java.util.UUID

/**
 * Answers [RegionRules] with WorldGuard's region query. Fails OPEN: any error is logged once and the action is allowed,
 * so a broken WorldGuard can never lock players out of their waystones. Holders with `waystonewarps.bypass.region` are
 * never held back.
 */
class WorldGuardRegionRules(private val warning: (String) -> Unit) : RegionRules {
    @Volatile
    private var warned = false

    override fun allows(flag: RegionFlag, playerId: UUID, worldId: UUID, x: Int, y: Int, z: Int): Boolean {
        return try {
            val stateFlag = WorldGuardFlags.flagFor(flag) ?: return true
            val player = Bukkit.getPlayer(playerId) ?: return true
            if (player.hasPermission("waystonewarps.bypass.region")) return true
            val world = Bukkit.getWorld(worldId) ?: return true
            val location = BukkitAdapter.adapt(Location(world, x + 0.5, y.toDouble(), z + 0.5))
            val query = WorldGuard.getInstance().platform.regionContainer.createQuery()
            query.testState(location, WorldGuardPlugin.inst().wrapPlayer(player), stateFlag)
        } catch (e: Throwable) {
            if (!warned) {
                warned = true
                warning("WorldGuard region check failed, waystone flags are ignored: ${e.message ?: e}")
            }
            true
        }
    }
}
