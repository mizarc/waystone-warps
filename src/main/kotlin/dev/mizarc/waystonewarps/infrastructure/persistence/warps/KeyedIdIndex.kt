package dev.mizarc.waystonewarps.infrastructure.persistence.warps

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds every id filed under one key (every waystone of a player, of a world, with a given name...) in one hash lookup
 * instead of scanning all of them.
 *
 * Each id sits under exactly one key. The index remembers which, so [put] with a new key moves the id and [remove]
 * works even if the object the id belongs to was changed in place before it was saved. Reads take no lock and are safe
 * from any region thread; writes are serialised.
 *
 * [idsOf] returns a live view that is safe to iterate while others write, but it may or may not show a change made
 * during the iteration. Callers check each hit against the real object, so a stale hit is harmless.
 */
internal class KeyedIdIndex<K : Any> {
    private val idsByKey = ConcurrentHashMap<K, MutableSet<UUID>>()
    private val keyById = ConcurrentHashMap<UUID, K>()

    /** Files [id] under [key], moving it if it was filed under another key. */
    @Synchronized
    fun put(id: UUID, key: K) {
        val previous = keyById.put(id, key)
        if (previous != null && previous != key) drop(previous, id)
        idsByKey.computeIfAbsent(key) { ConcurrentHashMap.newKeySet() }.add(id)
    }

    /** Forgets [id]. Does nothing if it was not filed. */
    @Synchronized
    fun remove(id: UUID) {
        val key = keyById.remove(id) ?: return
        drop(key, id)
    }

    /** The ids filed under [key]. Never null. */
    fun idsOf(key: K): Set<UUID> = idsByKey[key] ?: emptySet()

    private fun drop(key: K, id: UUID) {
        val ids = idsByKey[key] ?: return
        ids.remove(id)
        if (ids.isEmpty()) idsByKey.remove(key)
    }
}
