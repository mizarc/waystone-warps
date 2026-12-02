package dev.mizarc.waystonewarps.infrastructure.services

import com.destroystokyo.paper.ParticleBuilder
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.PlayerParticleService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Bukkit
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.entity.Player
import java.util.*
import java.util.concurrent.ConcurrentHashMap


class PlayerParticleServiceBukkit(private val scheduler: PlatformScheduler,
                                  private val playerAttributeService: PlayerAttributeService): PlayerParticleService {
    private val activeParticles = ConcurrentHashMap<UUID, Task>()

    override fun spawnPreParticles(playerId: UUID) {
        val player = Bukkit.getPlayer(playerId) ?: return
        var teleportTime = playerAttributeService.getTeleportTimer(playerId) * 20

        // Runs on the player's own thread, and stops by itself if they log off
        val particles = scheduler.runForEntityTimer(player, 1L, 1L, onRetired = { activeParticles.remove(playerId) }) { handle ->
            if (!player.isOnline) {
                handle.cancel()
                activeParticles.remove(playerId)
                return@runForEntityTimer
            }

            teleportTime -= 1
            if (teleportTime == 80) {
                player.world.playSound(player.location, Sound.BLOCK_PORTAL_TRIGGER, 1.0f, 1.0f)
            }

            player.world.spawnParticle(Particle.PORTAL, player.location, 1)
        }
        activeParticles.put(player.uniqueId, particles)?.cancel()
    }

    override fun spawnPostParticles(playerId: UUID) {
        val player = Bukkit.getPlayer(playerId) ?: return
        if (!scheduler.isFolia) {
            showArrival(player)
            return
        }

        // On Folia the teleport finishes a moment after it is requested, so wait until the player has actually
        // arrived somewhere else before showing the effect (giving up after about three seconds)
        val startWorld = player.world
        val start = player.location
        var checks = 0
        scheduler.runForEntityTimer(player, 1L, 2L) { handle ->
            checks++
            val moved = player.world != startWorld || player.location.distanceSquared(start) > 4.0
            if (moved) {
                showArrival(player)
                handle.cancel()
            } else if (checks >= 30) {
                handle.cancel()
            }
        }
    }

    private fun showArrival(player: Player) {
        val playerLocation = player.location
        ParticleBuilder(Particle.REVERSE_PORTAL)
            .location(playerLocation)
            .offset(0.5, 1.0, 0.5)
            .count(100)
            .spawn()

        // Play teleport sound
        playerLocation.world.playSound(playerLocation, Sound.ENTITY_PLAYER_TELEPORT, 1.0f, 1.0f)
    }

    override fun removeParticles(playerId: UUID) {
        activeParticles.remove(playerId)?.cancel()
    }
}
