package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.discovery.DiscoverNearbyWarps
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.SoundCategory
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Discovers a waystone when a player walks within `discovery_proximity_radius` blocks of it. Off when the radius is 0
 * (the default), and then costs one config read per move event. When on, a player is only checked when they enter a
 * new block and at most once a second, so a server with many waystones is not scanned on every step.
 */
class ProximityDiscoveryListener(
    private val configService: ConfigService,
    private val localizationProvider: LocalizationProvider
) : Listener, KoinComponent {
    private val discoverNearbyWarps: DiscoverNearbyWarps by inject()
    private val lastCheck = ConcurrentHashMap<UUID, Long>()

    @EventHandler(ignoreCancelled = true)
    fun onPlayerMove(event: PlayerMoveEvent) {
        val radius = configService.getDiscoveryProximityRadius()
        if (radius <= 0) return
        val from = event.from
        val to = event.to
        if (from.blockX == to.blockX && from.blockY == to.blockY && from.blockZ == to.blockZ) return

        val player = event.player
        val now = System.currentTimeMillis()
        val last = lastCheck[player.uniqueId]
        if (last != null && now - last < CHECK_INTERVAL_MILLIS) return
        lastCheck[player.uniqueId] = now

        if (!player.hasPermission("waystonewarps.discover")) return
        val point = WorldPoint(player.world.uid, to.x, to.y, to.z)
        val found = discoverNearbyWarps.execute(
            player.uniqueId, point, radius, player.hasPermission("waystonewarps.bypass.private_access")
        )
        for (warp in found) announce(player, warp)
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        lastCheck.remove(event.player.uniqueId)
    }

    /** Effects are played around the player, who is on this thread, rather than at the waystone, which may not be. */
    private fun announce(player: Player, warp: Warp) {
        val text = localizationProvider.get(player.uniqueId, LocalizationKeys.FEEDBACK_DISCOVERY_NEARBY, WarpNames.plain(warp.name))
        player.sendActionBar(Component.text(text).color(PrimaryColourPalette.SUCCESS.color))
        val location = player.location.add(0.0, 1.0, 0.0)
        player.world.spawnParticle(Particle.TOTEM_OF_UNDYING, location, 20)
        player.world.playSound(location, Sound.BLOCK_AMETHYST_BLOCK_HIT, SoundCategory.BLOCKS, 1.0f, 1.0f)
    }

    private companion object {
        const val CHECK_INTERVAL_MILLIS = 1000L
    }
}
