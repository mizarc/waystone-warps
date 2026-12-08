package dev.mizarc.waystonewarps.domain.trash

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.warps.Warp
import java.time.Instant
import java.util.UUID

/**
 * Why a waystone ended up in the trash. The names are stored in the database as text, so never rename one: add a new
 * one.
 */
enum class DeleteReason {
    /** Its owner (or someone with the break permission) broke it. */
    PLAYER_BREAK,

    /** An admin deleted it with a command or from the admin menu. */
    ADMIN_DELETE,

    /** The inactive-owner cleanup removed it. */
    INACTIVE;

    companion object {
        /** The reason stored under [name]. A name this version does not know (from a newer one) reads as an admin delete. */
        fun fromStored(name: String?): DeleteReason = entries.firstOrNull { it.name == name } ?: ADMIN_DELETE
    }
}

/** A co-owner of a deleted waystone and what they were allowed to do. */
data class ArchivedCoOwner(val playerId: UUID, val permissions: CoOwnerPermissions)

/** One player's discovery of a deleted waystone, as it was. */
data class ArchivedDiscovery(
    val playerId: UUID,
    val discoveredTime: Instant,
    val lastVisitedTime: Instant,
    val isFavourite: Boolean
)

/**
 * A waystone in the trash: a copy of it as it was, plus the lists that hung on it (they are cleared when it is
 * deleted), so an admin can put it back.
 *
 * @property warp The waystone as it was when it was deleted (a copy, so later changes elsewhere cannot touch it).
 * @property deletedAt When it was deleted.
 * @property deletedBy Who deleted it, or null when the plugin did it by itself.
 */
data class DeletedWarp(
    val warp: Warp,
    val deletedAt: Instant,
    val deletedBy: UUID?,
    val reason: DeleteReason,
    val coOwners: List<ArchivedCoOwner> = emptyList(),
    val whitelist: List<UUID> = emptyList(),
    val discoveries: List<ArchivedDiscovery> = emptyList()
) {
    /** The id of the waystone, which is also the id of its trash entry. */
    val id: UUID get() = warp.id
}
