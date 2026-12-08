package dev.mizarc.waystonewarps.application.services

import java.util.concurrent.ConcurrentHashMap

/**
 * Small thread-safe cache: entries expire after [ttlMillis], and the map never holds more than [maxSize] entries
 * (when full, expired entries go first, then the whole map is cleared). Holds plain values only.
 */
class TtlCache<K : Any, V : Any>(
    private val ttlMillis: Long,
    private val maxSize: Int,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private class Entry<V>(val value: V, val expires: Long)

    private val map = ConcurrentHashMap<K, Entry<V>>()

    /** The cached value, or null when absent or expired. Never computes. */
    fun peek(key: K): V? {
        val e = map[key] ?: return null
        return if (clock() < e.expires) e.value else null
    }

    /** The cached value, or [compute]'s result stored under [key]. [compute] runs on the caller's thread. */
    fun getOrCompute(key: K, compute: () -> V): V {
        peek(key)?.let { return it }
        val value = compute()
        put(key, value)
        return value
    }

    fun put(key: K, value: V) {
        if (map.size >= maxSize && !map.containsKey(key)) {
            val now = clock()
            map.entries.removeIf { it.value.expires <= now }
            if (map.size >= maxSize) map.clear()
        }
        map[key] = Entry(value, clock() + ttlMillis)
    }

    fun size(): Int = map.size
    fun clear() = map.clear()
}
