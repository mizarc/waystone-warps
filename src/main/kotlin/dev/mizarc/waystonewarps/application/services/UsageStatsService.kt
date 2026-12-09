package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageRepository
import dev.mizarc.waystonewarps.domain.usage.UsageSnapshot
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.LongAdder
import java.util.function.LongBinaryOperator
import java.util.logging.Logger

/**
 * The usage counters, kept in memory and saved in the background ("write behind").
 *
 * [record] only bumps numbers in memory and marks them changed: no database work, no lock, so it is safe on any
 * thread, including a Folia region thread in the middle of a teleport. The changed counters are saved later, as
 * ABSOLUTE totals (see [UsageSnapshot]), by whichever of these comes first: the timer ([flush]), the database writer
 * when it is about to run a batch anyway ([takeChangesIfDue]), a world save, or shutdown ([flushAll]). A crash loses
 * at most the teleports counted since the last save.
 *
 * Thread safety: a counter is a [LongAdder] plus an atomic last-used time. A save first REMOVES the id from the
 * changed set and only then reads the total, so a teleport counted in between puts the id back and is saved next
 * time; nothing is ever lost, and two savers can never both take the same id.
 *
 * [startEnabled] is read once: switching `usage_stats` on needs a restart, because counting from zero and then saving
 * absolute totals would overwrite the stored ones. If the stored counters cannot be read, the service stays off for
 * the whole run for the same reason (the stored rows are left exactly as they are).
 *
 * Keep [clock] LAST and pass it by name in tests (`clock = { now }`): a trailing lambda would bind to it.
 */
class UsageStatsService(
    private val repository: UsageRepository,
    startEnabled: Boolean,
    private val logger: Logger = Logger.getLogger("WaystoneWarps"),
    private val piggybackMinMillis: Long = DEFAULT_PIGGYBACK_MILLIS,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : UsageStats {
    private class Counter(total: Long, last: Long) {
        val count = LongAdder().also { if (total != 0L) it.add(total) }
        val lastUsed = AtomicLong(last)
    }

    private val warps = ConcurrentHashMap<UUID, Counter>()
    private val players = ConcurrentHashMap<UUID, Counter>()
    // One entry per (player, waystone) pair actually used; not capped
    private val pairs = ConcurrentHashMap<Pair<UUID, UUID>, LongAdder>()
    private val warpDirty: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val playerDirty: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val pairDirty: MutableSet<Pair<UUID, UUID>> = ConcurrentHashMap.newKeySet()
    // Everything counted this run, so the final save at shutdown can write it all again whatever the order of earlier saves
    private val warpTouched: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val playerTouched: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val pairTouched: MutableSet<Pair<UUID, UUID>> = ConcurrentHashMap.newKeySet()
    @Volatile private var lastSaveAt: Long = 0
    private val active: Boolean

    override val enabled: Boolean get() = active

    init {
        var loaded = false
        if (startEnabled) {
            try {
                for ((id, usage) in repository.loadWarpUsage()) warps[id] = Counter(usage.teleports, usage.lastUsed)
                for ((id, usage) in repository.loadPlayerUsage()) players[id] = Counter(usage.teleports, usage.lastUsed)
                for ((key, total) in repository.loadWarpPlayerUsage()) {
                    pairs[key] = LongAdder().also { if (total != 0L) it.add(total) }
                }
                loaded = true
            } catch (e: Exception) {
                warps.clear()
                players.clear()
                pairs.clear()
                logger.warning("The usage statistics could not be read (${e.message}), so they are off until the next start. " +
                    "The stored counters were not changed.")
            }
        }
        active = loaded
        lastSaveAt = clock()
    }

    override fun record(warpId: UUID, playerId: UUID, now: Instant) {
        if (!active) return
        val millis = now.toEpochMilli()
        bump(warps, warpDirty, warpTouched, warpId, millis)
        bump(players, playerDirty, playerTouched, playerId, millis)
        val key = playerId to warpId
        pairs.computeIfAbsent(key) { LongAdder() }.increment()
        // After the increment, like bump
        pairTouched.add(key)
        pairDirty.add(key)
    }

    override fun playerWarpTeleports(playerId: UUID, warpId: UUID): Long =
        if (!active) 0L else pairs[playerId to warpId]?.sum() ?: 0L

    private fun bump(counters: ConcurrentHashMap<UUID, Counter>, dirty: MutableSet<UUID>, touched: MutableSet<UUID>,
                     id: UUID, millis: Long) {
        val counter = counters.computeIfAbsent(id) { Counter(0, 0) }
        counter.count.increment()
        counter.lastUsed.accumulateAndGet(millis, LongBinaryOperator { a, b -> if (a > b) a else b })
        // After the increment: a save that already took this id sees it again and saves the new total next time
        touched.add(id)
        dirty.add(id)
    }

    override fun teleportsOf(warpId: UUID): Long = warps[warpId]?.count?.sum() ?: 0L

    override fun lastUsedOf(warpId: UUID): Instant? = instantOrNull(warps[warpId]?.lastUsed?.get() ?: 0L)

    override fun playerTeleports(playerId: UUID): Long = players[playerId]?.count?.sum() ?: 0L

    override fun playerLastUsed(playerId: UUID): Instant? = instantOrNull(players[playerId]?.lastUsed?.get() ?: 0L)

    override fun topWarps(count: Int): List<UsageEntry> = top(warps, count)

    override fun topPlayers(count: Int): List<UsageEntry> = top(players, count)

    /** Every player's teleports added up: each teleport is counted once, even if its waystone is gone since. */
    override fun totalTeleports(): Long = players.values.sumOf { it.count.sum() }

    override fun dirtyCount(): Int = warpDirty.size + playerDirty.size + pairDirty.size

    override fun warpRows(): Int = warps.size

    override fun playerRows(): Int = players.size

    private fun top(counters: ConcurrentHashMap<UUID, Counter>, count: Int): List<UsageEntry> {
        if (!active || count <= 0) return emptyList()
        return counters.entries
            .map { Triple(it.key, it.value.count.sum(), it.value.lastUsed.get()) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Triple<UUID, Long, Long>> { it.second }
                .thenByDescending { it.third }
                .thenBy { it.first })
            .take(count)
            .map { UsageEntry(it.first, it.second, instantOrNull(it.third)) }
    }

    /**
     * Takes every counter that changed since the last take: they are not marked changed any more afterwards, so the
     * caller must save the result (or the counters wait for their next bump or the final save). Empty when off.
     */
    fun takeChanges(): UsageSnapshot {
        if (!active) return UsageSnapshot(emptyMap(), emptyMap(), emptyMap())
        val snapshot = UsageSnapshot(take(warps, warpDirty), take(players, playerDirty), takePairs())
        if (!snapshot.isEmpty) lastSaveAt = clock()
        return snapshot
    }

    /**
     * For the database writer, which asks right before it runs a batch: the changed counters, but only when something
     * changed AND at least [piggybackMinMillis] passed since the last save. Without that wait, every single write on a
     * busy server would also write counters.
     */
    fun takeChangesIfDue(): UsageSnapshot? {
        if (!active) return null
        if (warpDirty.isEmpty() && playerDirty.isEmpty() && pairDirty.isEmpty()) return null
        if (clock() - lastSaveAt < piggybackMinMillis) return null
        return takeChanges().takeUnless { it.isEmpty }
    }

    /** Saves what changed. Returns how many counters were handed to the database writer. */
    fun flush(): Int = save(takeChanges())

    /**
     * The final save at shutdown: writes EVERY counter touched this run, changed since the last save or not. Two
     * savers racing could in theory leave an older total in the database (the newer one is saved first), and this
     * makes the stored value right again. Call it before the database writer shuts down.
     */
    fun flushAll(): Int {
        if (!active) return 0
        val snapshot = UsageSnapshot(takeEvery(warps, warpTouched, warpDirty), takeEvery(players, playerTouched, playerDirty),
            takeEveryPair())
        return save(snapshot)
    }

    private fun take(counters: ConcurrentHashMap<UUID, Counter>, dirty: MutableSet<UUID>): Map<UUID, UsageCount> {
        if (dirty.isEmpty()) return emptyMap()
        val taken = HashMap<UUID, UsageCount>()
        for (id in ArrayList(dirty)) {
            // Another saver took it first
            if (!dirty.remove(id)) continue
            val counter = counters[id] ?: continue
            taken[id] = UsageCount(counter.count.sum(), counter.lastUsed.get())
        }
        return taken
    }

    private fun takePairs(): Map<Pair<UUID, UUID>, Long> {
        if (pairDirty.isEmpty()) return emptyMap()
        val taken = HashMap<Pair<UUID, UUID>, Long>()
        for (key in ArrayList(pairDirty)) {
            if (!pairDirty.remove(key)) continue
            val adder = pairs[key] ?: continue
            taken[key] = adder.sum()
        }
        return taken
    }

    private fun takeEveryPair(): Map<Pair<UUID, UUID>, Long> {
        val taken = HashMap<Pair<UUID, UUID>, Long>()
        for (key in ArrayList(pairTouched)) {
            pairDirty.remove(key)
            val adder = pairs[key] ?: continue
            taken[key] = adder.sum()
        }
        return taken
    }

    private fun takeEvery(counters: ConcurrentHashMap<UUID, Counter>, touched: MutableSet<UUID>,
                          dirty: MutableSet<UUID>): Map<UUID, UsageCount> {
        val taken = HashMap<UUID, UsageCount>()
        for (id in ArrayList(touched)) {
            dirty.remove(id)
            val counter = counters[id] ?: continue
            taken[id] = UsageCount(counter.count.sum(), counter.lastUsed.get())
        }
        return taken
    }

    /** A failed save (only possible with synchronous database writes) puts the counter back so the next save retries it. */
    private fun save(snapshot: UsageSnapshot): Int {
        var failures = 0
        for ((id, usage) in snapshot.warps) {
            try {
                repository.saveWarpUsage(id, usage)
            } catch (e: Exception) {
                warpDirty.add(id)
                if (failures++ == 0) logger.warning("Saving the usage statistics failed (${e.message}); it is tried again.")
            }
        }
        for ((id, usage) in snapshot.players) {
            try {
                repository.savePlayerUsage(id, usage)
            } catch (e: Exception) {
                playerDirty.add(id)
                if (failures++ == 0) logger.warning("Saving the usage statistics failed (${e.message}); it is tried again.")
            }
        }
        for ((key, total) in snapshot.pairs) {
            try {
                repository.saveWarpPlayerUsage(key.first, key.second, total)
            } catch (e: Exception) {
                pairDirty.add(key)
                if (failures++ == 0) logger.warning("Saving the usage statistics failed (${e.message}); it is tried again.")
            }
        }
        return snapshot.size - failures
    }

    companion object {
        /** The database writer adds the changed counters to a batch at most this often. */
        const val DEFAULT_PIGGYBACK_MILLIS = 10_000L

        private fun instantOrNull(millis: Long): Instant? = if (millis > 0) Instant.ofEpochMilli(millis) else null
    }
}
