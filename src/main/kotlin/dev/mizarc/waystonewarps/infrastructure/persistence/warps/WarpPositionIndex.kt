package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds the waystone standing on a block in one hash lookup, instead of scanning every waystone.
 *
 * Block events such as fluid flow ask this for every block that moves, so it has to be cheap and must not allocate
 * per waystone. Reads take no lock and are safe from any region thread. Writes (a waystone placed, moved or removed)
 * are rare and serialised.
 *
 * The index remembers where each waystone was indexed, so it stays right when a caller changes a waystone's position
 * in place before saving it: the old entry is found by the waystone's id, never by reading its current position.
 */
internal class WarpPositionIndex {
    private data class Key(val worldId: UUID, val x: Int, val y: Int, val z: Int)

    private val idAtKey = ConcurrentHashMap<Key, UUID>()
    private val keyOfWarp = ConcurrentHashMap<UUID, Key>()

    /** Indexes [warpId] at [position], moving it if it was indexed somewhere else. */
    @Synchronized
    fun put(warpId: UUID, worldId: UUID, position: Position3D) {
        val key = Key(worldId, position.x, position.y, position.z)
        val previous = keyOfWarp.put(warpId, key)
        if (previous != null && previous != key) release(previous, warpId)
        idAtKey[key] = warpId
    }

    /** Forgets [warpId]. Does nothing if it was not indexed. */
    @Synchronized
    fun remove(warpId: UUID) {
        val key = keyOfWarp.remove(warpId) ?: return
        release(key, warpId)
    }

    /** The id of the waystone at [position] in [worldId], or null. */
    fun idAt(worldId: UUID, position: Position3D): UUID? =
        idAtKey[Key(worldId, position.x, position.y, position.z)]

    /** Frees [key] if [warpId] held it. Another waystone stored at the same block (bad data) takes it over. */
    private fun release(key: Key, warpId: UUID) {
        if (idAtKey[key] != warpId) return
        idAtKey.remove(key)
        for ((otherId, otherKey) in keyOfWarp) {
            if (otherKey == key) {
                idAtKey[key] = otherId
                return
            }
        }
    }
}
