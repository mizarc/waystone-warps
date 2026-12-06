package dev.mizarc.waystonewarps.domain.audit

import java.time.Instant
import java.util.UUID

/**
 * What happened to a waystone. The names are stored in the database as text, so never rename one: add a new one.
 */
enum class AuditAction {
    CREATE, BREAK, ADMIN_DELETE, MOVE, RENAME, ACCESS, SKIN, TRANSFER,
    COOWNER_ADD, COOWNER_REMOVE, INACTIVE_FLAG, INACTIVE_GLOBAL, INACTIVE_REMOVE, RESTORE, INVALID_WORLD;

    companion object {
        /** The action stored under [name], or null for a name this version does not know (an entry from a newer one). */
        fun fromStored(name: String?): AuditAction? = entries.firstOrNull { it.name == name }
    }
}

/**
 * One line of the audit log. It holds copies of the waystone's name and place as they were at that moment, because
 * the waystone may be gone (or renamed or moved) by the time somebody reads the log.
 *
 * @property warpName The plain name (no colour codes).
 * @property location "world: x, y, z".
 * @property ownerId The owner at that moment.
 * @property actorId Who did it, or null when the plugin did it by itself (the inactive-owner check, an invalid world).
 * @property details A short free text such as "Old -> New".
 */
data class AuditEntry(
    val id: UUID,
    val time: Instant,
    val action: AuditAction,
    val warpId: UUID,
    val warpName: String,
    val location: String,
    val ownerId: UUID?,
    val actorId: UUID?,
    val details: String
)
