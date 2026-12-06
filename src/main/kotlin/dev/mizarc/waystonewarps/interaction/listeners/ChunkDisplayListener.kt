package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.world.AddAllDisplays
import dev.mizarc.waystonewarps.domain.positioning.DisplayPlacement
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.services.DisplayTags
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.world.EntitiesLoadEvent

/**
 * Sets waystones up when their chunk loads, instead of loading every chunk with a waystone at startup, and clears
 * displays that no longer belong to anything.
 *
 * When a chunk's entities load, the waystones standing in it are built if this server run has not built them yet, and
 * every waystone display in it is checked: one whose waystone is gone or moved away is removed, and so is one left
 * over from an earlier run when its waystone has already been built again. The work is done one tick later, because
 * entities are not meant to be added or removed while a chunk is still loading.
 */
class ChunkDisplayListener(
    private val platform: PlatformScheduler,
    private val tags: DisplayTags,
    private val warpRepository: WarpRepository,
    private val addAllDisplays: AddAllDisplays
): Listener {
    @EventHandler
    fun onEntitiesLoad(event: EntitiesLoadEvent) {
        val chunk = event.chunk
        val world = chunk.world
        val worldId = world.uid
        val chunkX = chunk.x
        val chunkZ = chunk.z

        // Most chunks have nothing to do with waystones, so find that out cheaply before scheduling anything
        val hasWaystone = warpRepository.getByWorld(worldId)
            .any { (it.position.x shr 4) == chunkX && (it.position.z shr 4) == chunkZ }
        val displays = event.entities.filter { tags.warpIdOf(it) != null }
        if (!hasWaystone && displays.isEmpty()) return

        val inChunk = Location(world, chunkX * 16.0 + 8.0, 64.0, chunkZ * 16.0 + 8.0)
        platform.runAtLocationLater(inChunk, 1L) {
            if (hasWaystone) addAllDisplays.executeForChunk(worldId, chunkX, chunkZ)
            for (display in displays) sweep(display)
        }
    }

    private fun sweep(display: Entity) {
        if (!display.isValid) return
        val warpId = tags.warpIdOf(display) ?: return
        val warp = warpRepository.getById(warpId)
        val location = display.location
        val orphan = warp == null || warp.worldId != location.world.uid ||
                !DisplayPlacement.isNearWaystone(warp.position.x, warp.position.y, warp.position.z,
                    location.x, location.y, location.z)
        val leftOver = !orphan && tags.isBuilt(warpId) && !tags.isFromThisRun(display)
        if (orphan || leftOver) {
            tags.forget(display)
            display.remove()
        }
    }
}
