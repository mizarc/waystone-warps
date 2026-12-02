package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.entity.Player
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Shows the waystone particles. One repeating timer hands each online player a small job on their own thread, which
 * checks the nearby waystones and shows them particles. Reading a player's position and sending them particles has to
 * happen on their own thread on Folia, so the work is organised around players instead of around waystones.
 */
class StructureParticleServiceBukkit(private val scheduler: PlatformScheduler,
                                     private val playerDiscoveryRepository: DiscoveryRepository,
                                     private val whitelistRepository: WhitelistRepository): StructureParticleService {
    private val activeWarps = ConcurrentHashMap<UUID, Warp>()
    private var timer: Task? = null

    override fun spawnParticles(warp: Warp) {
        activeWarps[warp.id] = warp
        startTimer()
    }

    override fun removeParticles(warp: Warp) {
        activeWarps.remove(warp.id)
    }

    @Synchronized
    private fun startTimer() {
        if (timer != null) return
        timer = scheduler.runGlobalTimer(1L, 5L) {
            for (player in Bukkit.getOnlinePlayers()) {
                scheduler.runForEntity(player) { showParticlesTo(player) }
            }
        }
    }

    private fun showParticlesTo(player: Player) {
        if (!player.isOnline || activeWarps.isEmpty()) return
        val world = player.world
        val playerLocation = player.location
        val range = Bukkit.getServer().viewDistance * 16.0

        for (warp in activeWarps.values) {
            if (warp.worldId != world.uid) continue
            val location = Location(world, warp.position.x + 0.5, warp.position.y + 0.5, warp.position.z + 0.5)
            if (playerLocation.distance(location) > range) continue

            val discovered = playerDiscoveryRepository.getByWarpAndPlayer(warp.id, player.uniqueId)
            val whitelisted = whitelistRepository.isWhitelisted(warp.id, player.uniqueId)

            if (warp.playerId == player.uniqueId) {
                player.spawnParticle(Particle.HAPPY_VILLAGER, location, 1, 0.5, 0.5, 0.5)
            } else if (warp.accessLevel == WarpAccess.GLOBAL) {
                player.spawnParticle(Particle.SCRAPE, location, 1, 0.5, 0.5, 0.5)
            } else if (warp.accessLevel == WarpAccess.PRIVATE && !whitelisted) {
                player.spawnParticle(Particle.WAX_ON, location, 1, 0.5, 0.5, 0.5)
            } else {
                val particle = if (discovered != null) Particle.SCRAPE else Particle.WAX_OFF
                player.spawnParticle(particle, location, 1, 0.5, 0.5, 0.5)
            }
        }
    }
}
