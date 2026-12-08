package dev.mizarc.waystonewarps.infrastructure.persistence.audit

import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.audit.AuditLogRepository
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.SqlRow
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import java.time.Instant
import java.util.UUID

/**
 * The audit log table. Like the other repositories it reads once at startup and keeps the newest [memoryLimit] entries
 * in memory; every write goes through the database writer.
 *
 * The time is stored as the epoch milliseconds written with leading zeros to 13 digits, so that it sorts and compares
 * correctly as text on both SQLite and MySQL (the row reader has no 64-bit number).
 */
class AuditLogRepositorySQLite(private val storage: Storage, private val memoryLimit: Int = 5000) : AuditLogRepository {
    private val t = storage.connection.tables
    private val lock = Any()
    // Oldest first. Guarded by [lock]
    private val entries = ArrayList<AuditEntry>()

    /** True once the database may hold entries the memory does not: the table was bigger than the window, or the window has been trimmed. */
    @Volatile private var olderMayExist = false

    init {
        val window = memoryLimit.coerceAtLeast(1)
        val rows = storage.connection.getResults("SELECT $COLUMNS FROM ${t.auditLog} ORDER BY eventTime DESC LIMIT ?", window)
        olderMayExist = rows.size >= window
        for (row in rows.reversed()) {
            entries += parse(row) ?: continue
        }
    }

    /** One row as an entry, or null for a row this version cannot read (an action from a newer version, a broken id). */
    private fun parse(row: SqlRow): AuditEntry? {
        val action = AuditAction.fromStored(row.getString("action")) ?: return null
        val time = row.getString("eventTime")?.toLongOrNull() ?: return null
        val id = runCatching { UUID.fromString(row.getString("id")) }.getOrNull() ?: return null
        val warpId = runCatching { UUID.fromString(row.getString("warpId")) }.getOrNull() ?: return null
        return AuditEntry(
            id, Instant.ofEpochMilli(time), action, warpId, row.getString("warpName") ?: "",
            row.getString("location") ?: "", uuidOrNull(row.getString("ownerId")),
            uuidOrNull(row.getString("actorId")), row.getString("details") ?: ""
        )
    }

    private fun uuidOrNull(text: String?): UUID? = text?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    override fun add(entry: AuditEntry) {
        storage.writer.write("add audit entry ${entry.id}",
            "INSERT INTO ${t.auditLog} (id, eventTime, action, warpId, warpName, location, ownerId, actorId, details) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            listOf(entry.id.toString(), stamp(entry.time), entry.action.name, entry.warpId.toString(), entry.warpName,
                entry.location, entry.ownerId?.toString(), entry.actorId?.toString(), entry.details)
        ) {
            synchronized(lock) {
                entries += entry
                if (entries.size > memoryLimit.coerceAtLeast(1)) {
                    entries.subList(0, entries.size - memoryLimit.coerceAtLeast(1)).clear()
                    olderMayExist = true
                }
            }
        }
    }

    override fun recent(limit: Int): List<AuditEntry> = newest(limit) { true }

    override fun byWarp(warpId: UUID, limit: Int): List<AuditEntry> = newest(limit) { it.warpId == warpId }

    override fun byPlayer(playerId: UUID, limit: Int): List<AuditEntry> =
        newest(limit) { it.ownerId == playerId || it.actorId == playerId }

    override fun searchOlder(filter: AuditFilter, limit: Int): List<AuditEntry> {
        if (limit <= 0 || !olderMayExist) return emptyList()
        val prefix = filter.warpIdPrefix
        // The prefix goes into a LIKE: only text that AuditFilter.byIdPrefix accepts (no wildcard) may get there
        if (prefix != null && AuditFilter.byIdPrefix(prefix)?.warpIdPrefix != prefix) return emptyList()

        // The memory holds everything newer than its oldest entry, and maybe more entries of that very millisecond
        val (oldest, sameMoment) = synchronized(lock) {
            val first = entries.minOfOrNull { it.time.toEpochMilli() }
            val ids = HashSet<UUID>()
            if (first != null) entries.filter { it.time.toEpochMilli() == first }.mapTo(ids) { it.id }
            Pair(first, ids)
        }
        val conditions = ArrayList<String>()
        val params = ArrayList<Any?>()
        if (oldest != null) { conditions += "eventTime <= ?"; params += stamp(oldest) }
        filter.warpId?.let { conditions += "warpId = ?"; params += it.toString() }
        if (prefix != null) { conditions += "warpId LIKE ?"; params += "$prefix%" }
        filter.playerId?.let { conditions += "(ownerId = ? OR actorId = ?)"; params += it.toString(); params += it.toString() }
        // Entries of the boundary moment that the memory already has are read too, and dropped below
        params += limit + sameMoment.size

        val where = if (conditions.isEmpty()) "" else " WHERE " + conditions.joinToString(" AND ")
        val rows = storage.connection.getResults(
            "SELECT $COLUMNS FROM ${t.auditLog}$where ORDER BY eventTime DESC LIMIT ?", *params.toTypedArray()
        )
        return rows.mapNotNull { parse(it) }
            .filterNot { it.time.toEpochMilli() == oldest && it.id in sameMoment }
            .take(limit)
    }

    override fun count(): Int = synchronized(lock) { entries.size }

    private fun newest(limit: Int, matches: (AuditEntry) -> Boolean): List<AuditEntry> {
        if (limit <= 0) return emptyList()
        synchronized(lock) {
            val found = ArrayList<AuditEntry>()
            for (i in entries.indices.reversed()) {
                val entry = entries[i]
                if (matches(entry)) found += entry
                if (found.size >= limit) break
            }
            return found
        }
    }

    override fun prune(olderThan: Instant?, keepNewest: Int) {
        if (olderThan != null) {
            storage.writer.write("prune audit log by age", "DELETE FROM ${t.auditLog} WHERE eventTime < ?",
                listOf(stamp(olderThan))
            ) { synchronized(lock) { entries.removeAll { it.time.isBefore(olderThan) } } }
        }
        if (keepNewest > 0) {
            // MySQL does not allow LIMIT inside IN (...), so the time of the oldest entry to keep is looked up first
            val boundary = storage.connection.getFirstRow(
                "SELECT eventTime FROM ${t.auditLog} ORDER BY eventTime DESC LIMIT 1 OFFSET ?", keepNewest
            )?.getString("eventTime")
            if (boundary != null) {
                storage.writer.write("prune audit log by count", "DELETE FROM ${t.auditLog} WHERE eventTime <= ?",
                    listOf(boundary)
                ) {
                    val cutoff = boundary.toLongOrNull()
                    if (cutoff != null) synchronized(lock) { entries.removeAll { it.time.toEpochMilli() <= cutoff } }
                }
            }
        }
    }

    private fun stamp(time: Instant): String = stamp(time.toEpochMilli())

    private fun stamp(millis: Long): String = millis.coerceAtLeast(0L).toString().padStart(13, '0')

    private companion object {
        const val COLUMNS = "id, eventTime, action, warpId, warpName, location, ownerId, actorId, details"
    }
}
