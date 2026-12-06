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
 *
 * Waystones are filed by chunk, so a player's job only looks at the few chunks around them instead of every waystone
 * on the server, and particles are only shown within [PARTICLE_RANGE] blocks.
 */
class StructureParticleServiceBukkit(private val scheduler: PlatformScheduler,
                                     private val playerDiscoveryRepository: DiscoveryRepository,
                                     private val whitelistRepository: WhitelistRepository): StructureParticleService {
    private data class ChunkKey(val worldId: UUID, val x: Int, val z: Int)

    /** Waystones by the chunk they stand in. */
    private val buckets = ConcurrentHashMap<ChunkKey, ConcurrentHashMap<UUID, Warp>>()
    /** The chunk each waystone was filed under, which stays right even after the waystone has moved. */
    private val filedUnder = ConcurrentHashMap<UUID, ChunkKey>()
    private var timer: Task? = null

    override fun spawnParticles(warp: Warp) {
        removeFiling(warp.id)
        val key = ChunkKey(warp.worldId, warp.position.x shr 4, warp.position.z shr 4)
        buckets.computeIfAbsent(key) { ConcurrentHashMap() }[warp.id] = warp
        filedUnder[warp.id] = key
        startTimer()
    }

    override fun removeParticles(warp: Warp) {
        removeFiling(warp.id)
    }

    private fun removeFiling(warpId: UUID) {
        val key = filedUnder.remove(warpId) ?: return
        buckets.computeIfPresent(key) { _, bucket ->
            bucket.remove(warpId)
            if (bucket.isEmpty()) null else bucket
        }
    }

    @Synchronized
    private fun startTimer() {
        if (timer != null) return
        timer = scheduler.runGlobalTimer(1L, 5L) {
            if (buckets.isEmpty()) return@runGlobalTimer
            for (player in Bukkit.getOnlinePlayers()) {
                scheduler.runForEntity(player) { showParticlesTo(player) }
            }
        }
    }

    private fun showParticlesTo(player: Player) {
        if (!player.isOnline || buckets.isEmpty()) return
        val world = player.world
        val playerLocation = player.location
        val centerChunkX = playerLocation.blockX shr 4
        val centerChunkZ = playerLocation.blockZ shr 4

        for (chunkX in centerChunkX - CHUNK_RADIUS..centerChunkX + CHUNK_RADIUS) {
            for (chunkZ in centerChunkZ - CHUNK_RADIUS..centerChunkZ + CHUNK_RADIUS) {
                val bucket = buckets[ChunkKey(world.uid, chunkX, chunkZ)] ?: continue
                for (warp in bucket.values) showParticles(player, world, playerLocation, warp)
            }
        }
    }

    private fun showParticles(player: Player, world: org.bukkit.World, playerLocation: Location, warp: Warp) {
        val x = warp.position.x + 0.5
        val y = warp.position.y + 0.5
        val z = warp.position.z + 0.5
        val dx = playerLocation.x - x
        val dy = playerLocation.y - y
        val dz = playerLocation.z - z
        if (dx * dx + dy * dy + dz * dz > PARTICLE_RANGE * PARTICLE_RANGE) return
        val location = Location(world, x, y, z)

        if (warp.playerId == player.uniqueId) {
            player.spawnParticle(Particle.HAPPY_VILLAGER, location, 1, 0.5, 0.5, 0.5)
        } else if (warp.accessLevel == WarpAccess.GLOBAL) {
            player.spawnParticle(Particle.SCRAPE, location, 1, 0.5, 0.5, 0.5)
        } else if (warp.accessLevel == WarpAccess.PRIVATE && !whitelistRepository.isWhitelisted(warp.id, player.uniqueId)) {
            player.spawnParticle(Particle.WAX_ON, location, 1, 0.5, 0.5, 0.5)
        } else {
            val discovered = playerDiscoveryRepository.getByWarpAndPlayer(warp.id, player.uniqueId)
            val particle = if (discovered != null) Particle.SCRAPE else Particle.WAX_OFF
            player.spawnParticle(particle, location, 1, 0.5, 0.5, 0.5)
        }
    }

    private companion object {
        /** How far away a player still sees the particles. The client stops drawing particles at about this distance. */
        const val PARTICLE_RANGE = 32.0
        /** Chunks around the player's chunk that can hold a waystone within [PARTICLE_RANGE]. */
        const val CHUNK_RADIUS = 2
    }
}
