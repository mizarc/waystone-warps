package dev.mizarc.waystonewarps.infrastructure.services

import net.kyori.adventure.text.TextComponent
import org.bukkit.NamespacedKey
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Marks the block displays and holograms of a waystone and tells which waystone one belongs to.
 *
 * A display carries its waystone's id in its persistent data. Displays made by older versions carry it as their
 * custom name instead, so both forms are understood; new ones only get the tag.
 *
 * It also remembers, for this server run only, which displays were made now and which waystones were already built, so
 * a display left over from an earlier run can be told apart from one that is simply being loaded again.
 */
class DisplayTags(plugin: Plugin) {
    private val key = NamespacedKey(plugin, "warp_id")
    private val createdThisRun = ConcurrentHashMap.newKeySet<UUID>()
    private val builtThisRun = ConcurrentHashMap.newKeySet<UUID>()

    /** Marks [entity] as a display of the waystone [warpId]. */
    fun tag(entity: Entity, warpId: UUID) {
        entity.persistentDataContainer.set(key, PersistentDataType.STRING, warpId.toString())
        createdThisRun.add(entity.uniqueId)
    }

    /** Call when a display is removed, so it is not remembered for nothing. */
    fun forget(entity: Entity) {
        createdThisRun.remove(entity.uniqueId)
    }

    /** The waystone a display belongs to (by tag, or by the old custom name), or null if it is not one of ours. */
    fun warpIdOf(entity: Entity): UUID? {
        if (entity !is Display) return null
        entity.persistentDataContainer.get(key, PersistentDataType.STRING)?.let { return parse(it) }
        val name = entity.customName() as? TextComponent ?: return null
        return parse(name.content())
    }

    /** True for a display made during this server run. */
    fun isFromThisRun(entity: Entity): Boolean = createdThisRun.contains(entity.uniqueId)

    fun markBuilt(warpId: UUID) { builtThisRun.add(warpId) }

    fun markUnbuilt(warpId: UUID) { builtThisRun.remove(warpId) }

    /** True when the waystone's structure was built during this server run. */
    fun isBuilt(warpId: UUID): Boolean = builtThisRun.contains(warpId)

    private fun parse(text: String): UUID? = runCatching { UUID.fromString(text) }.getOrNull()
}
