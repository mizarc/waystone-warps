package dev.mizarc.waystonewarps.infrastructure.persistence.usage

import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageRepository
import dev.mizarc.waystonewarps.domain.usage.UsageSnapshot
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.WriteStatement
import java.util.UUID

/**
 * The usage counter tables (`warp_usage`, `player_usage`). Like the other repositories it reads everything once at
 * startup; the counters themselves live in the usage service, so this class keeps nothing in memory. Every write goes
 * through the database writer and replaces the whole row (`REPLACE INTO` is one statement in SQLite and MySQL), with
 * the ABSOLUTE totals, so a repeated or late write can never count a teleport twice.
 *
 * Ids are bound as text, like in the notification repository.
 */
class UsageRepositorySQLite(private val storage: Storage) : UsageRepository {
    private val t = storage.connection.tables

    private val replaceWarp = "REPLACE INTO ${t.warpUsage} (warpId, teleports, lastUsed) VALUES (?, ?, ?)"
    private val replacePlayer = "REPLACE INTO ${t.playerUsage} (playerId, teleports, lastUsed) VALUES (?, ?, ?)"

    private val replacePair = "REPLACE INTO ${t.warpPlayerUsage} (playerId, warpId, teleports) VALUES (?, ?, ?)"

    override fun loadWarpUsage(): Map<UUID, UsageCount> =
        load("SELECT warpId, teleports, lastUsed FROM ${t.warpUsage}", "warpId")

    override fun loadPlayerUsage(): Map<UUID, UsageCount> =
        load("SELECT playerId, teleports, lastUsed FROM ${t.playerUsage}", "playerId")

    /**
     * A row with an id that is not a UUID can never be used, so it is skipped. A row whose numbers cannot be read
     * throws instead: the service then stays off and leaves the stored counters alone, rather than saving a smaller
     * total over a real one.
     */
    private fun load(sql: String, idColumn: String): Map<UUID, UsageCount> {
        val loaded = HashMap<UUID, UsageCount>()
        for (row in storage.connection.getResults(sql)) {
            val id = runCatching { UUID.fromString(row.getString(idColumn)) }.getOrNull() ?: continue
            val teleports = row.getLong("teleports") ?: throw IllegalStateException("unreadable teleports for $id")
            val lastUsed = row.getLong("lastUsed") ?: 0L
            loaded[id] = UsageCount(teleports.coerceAtLeast(0L), lastUsed.coerceAtLeast(0L))
        }
        return loaded
    }

    override fun saveWarpUsage(warpId: UUID, usage: UsageCount) {
        storage.writer.write("save usage of waystone $warpId", replaceWarp,
            listOf<Any?>(warpId.toString(), usage.teleports, usage.lastUsed)) {}
    }

    override fun savePlayerUsage(playerId: UUID, usage: UsageCount) {
        storage.writer.write("save usage of player $playerId", replacePlayer,
            listOf<Any?>(playerId.toString(), usage.teleports, usage.lastUsed)) {}
    }

    /** Rows with an id that is not a UUID are skipped; an unreadable `teleports` throws (see [load]). */
    override fun loadWarpPlayerUsage(): Map<Pair<UUID, UUID>, Long> {
        val loaded = HashMap<Pair<UUID, UUID>, Long>()
        for (row in storage.connection.getResults("SELECT playerId, warpId, teleports FROM ${t.warpPlayerUsage}")) {
            val playerId = runCatching { UUID.fromString(row.getString("playerId")) }.getOrNull() ?: continue
            val warpId = runCatching { UUID.fromString(row.getString("warpId")) }.getOrNull() ?: continue
            val teleports = row.getLong("teleports")
                ?: throw IllegalStateException("unreadable teleports for $playerId at $warpId")
            loaded[playerId to warpId] = teleports.coerceAtLeast(0L)
        }
        return loaded
    }

    override fun saveWarpPlayerUsage(playerId: UUID, warpId: UUID, teleports: Long) {
        storage.writer.write("save usage of player $playerId at waystone $warpId", replacePair,
            listOf<Any?>(playerId.toString(), warpId.toString(), teleports)) {}
    }

    /** The statements that save [snapshot], for the database writer to add to a batch it runs anyway. */
    fun statementsFor(snapshot: UsageSnapshot): List<WriteStatement> {
        val statements = ArrayList<WriteStatement>(snapshot.size)
        for ((id, usage) in snapshot.warps) {
            statements += WriteStatement(replaceWarp, arrayOf<Any?>(id.toString(), usage.teleports, usage.lastUsed))
        }
        for ((id, usage) in snapshot.players) {
            statements += WriteStatement(replacePlayer, arrayOf<Any?>(id.toString(), usage.teleports, usage.lastUsed))
        }
        for ((pair, teleports) in snapshot.pairs) {
            statements += WriteStatement(replacePair, arrayOf<Any?>(pair.first.toString(), pair.second.toString(), teleports))
        }
        return statements
    }

    /**
     * Lets the database writer ask [changes] for counters to save whenever it is about to run a batch anyway, so they
     * ride along in that transaction instead of waking the writer up on their own. [changes] returns null when there is
     * nothing to save yet. Does nothing for a writer that does not batch (synchronous writes, or a database without
     * transactions): the timer, world save and shutdown still save the counters.
     */
    fun attachToWriter(changes: () -> UsageSnapshot?) {
        storage.writer.beforeBatch = {
            val snapshot = changes()
            if (snapshot == null) emptyList() else statementsFor(snapshot)
        }
    }
}
