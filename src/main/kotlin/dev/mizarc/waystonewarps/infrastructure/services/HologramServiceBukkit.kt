package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.mappers.toLocation
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.JoinConfiguration
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.util.BoundingBox
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import org.bukkit.entity.TextDisplay

class HologramServiceBukkit(
    private val scheduler: PlatformScheduler,
    private val configService: ConfigService,
    /** The line under the name, given the three coordinates as text. Holograms are shared, so it is in the server language. */
    private val coordinatesText: (String, String, String) -> String = { x, y, z -> "X: $x  Y: $y  Z: $z" }
): HologramService {
    // Where each hologram was last placed, so it can still be found after its waystone has been moved
    private val placedAt = ConcurrentHashMap<UUID, Location>()

    override fun spawnHologram(warp: Warp) {
        if (!configService.hologramsEnabled()) return
        val world = Bukkit.getWorld(warp.worldId) ?: return
        val location = warp.position.toLocation(world)

        // Create the display component consisting of a name and, unless the waystone is private, its coordinates.
        // A hologram is seen by everyone nearby, so a private waystone must not give away where it is.
        val nameComponent = Component.text(warp.name)
            .color(NamedTextColor.GOLD)
            .decorate(TextDecoration.BOLD)
        val coordinatesComponent = Component.text(coordinatesText(warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString()))
            .color(NamedTextColor.GRAY)
        val componentsToJoin = if (warp.accessLevel == WarpAccess.PRIVATE) listOf(nameComponent)
                               else listOf(nameComponent, coordinatesComponent)
        val combinedText = Component.join(
            JoinConfiguration.separator(Component.newline()), componentsToJoin)

        // Display the hologram on the thread that owns the waystone's location
        placedAt[warp.id] = location.clone()
        scheduler.runAtLocationLoaded(location) {
            removeHologramNear(warp.id, location)
            val display: TextDisplay = world.spawn(location.clone().add(0.5, 1.5, 0.5), TextDisplay::class.java) { entity ->
                entity.text(combinedText)
                entity.billboard = Display.Billboard.VERTICAL
            }
            display.customName(Component.text((warp.id.toString())))
        }
    }

    override fun updateHologram(warp: Warp) {
        if (!configService.hologramsEnabled()) {
            removeHologram(warp)
            return
        }
        // The waystone may have moved, so clear wherever the old hologram was, then place it at the current spot
        val world = Bukkit.getWorld(warp.worldId)
        val current = world?.let { warp.position.toLocation(it) }
        placedAt[warp.id]?.takeIf { current == null || !sameBlock(it, current) }?.let { removeAt(warp.id, it) }
        spawnHologram(warp)
    }

    override fun removeHologram(warp: Warp) {
        val world = Bukkit.getWorld(warp.worldId)
        val current = world?.let { warp.position.toLocation(it) }
        val previous = placedAt.remove(warp.id)
        if (previous != null) removeAt(warp.id, previous)
        if (current != null && (previous == null || !sameBlock(previous, current))) removeAt(warp.id, current)
    }

    private fun removeAt(warpId: UUID, location: Location) {
        scheduler.runAtLocationLoaded(location) { removeHologramNear(warpId, location) }
    }

    private fun sameBlock(a: Location, b: Location): Boolean =
        a.world == b.world && a.blockX == b.blockX && a.blockY == b.blockY && a.blockZ == b.blockZ

    private fun removeHologramNear(warpId: UUID, location: Location) {
        // Only the area around the waystone is searched. Folia doesn't allow listing every entity in a world
        val center = location.clone().add(0.5, 1.0, 0.5)
        val entities = center.world.getNearbyEntities(BoundingBox.of(center, 3.0, 4.0, 3.0))
        for (entity in entities) {
            if (entity !is TextDisplay) continue
            val customName = entity.customName() ?: continue
            if (customName is TextComponent && customName.content() == warpId.toString()) {
                entity.remove()
            }
        }
    }
}
