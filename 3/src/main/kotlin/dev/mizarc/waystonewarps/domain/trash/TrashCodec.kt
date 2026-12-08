package dev.mizarc.waystonewarps.domain.trash

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import java.time.Instant
import java.util.UUID

/**
 * Turns the lists of a trash entry into text for one database column and back. A damaged piece reads as missing
 * instead of failing, so one bad entry never stops the rest from loading.
 *
 * - co-owners: `uuid:mask,uuid:mask` (the mask is the stored form of the permissions)
 * - whitelist: `uuid,uuid`
 * - discoveries: `uuid:discoveredMillis:visitedMillis:favourite(0|1),...`
 */
object TrashCodec {
    fun encodeCoOwners(list: List<ArchivedCoOwner>): String =
        list.joinToString(",") { "${it.playerId}:${it.permissions.mask}" }

    fun decodeCoOwners(text: String?): List<ArchivedCoOwner> = pieces(text).mapNotNull { piece ->
        val parts = piece.split(':')
        val id = uuid(parts.getOrNull(0)) ?: return@mapNotNull null
        ArchivedCoOwner(id, CoOwnerPermissions.fromStored(parts.getOrNull(1)?.toIntOrNull()))
    }

    fun encodeWhitelist(list: List<UUID>): String = list.joinToString(",")

    fun decodeWhitelist(text: String?): List<UUID> = pieces(text).mapNotNull { uuid(it) }

    fun encodeDiscoveries(list: List<ArchivedDiscovery>): String = list.joinToString(",") {
        "${it.playerId}:${it.discoveredTime.toEpochMilli()}:${it.lastVisitedTime.toEpochMilli()}:${if (it.isFavourite) 1 else 0}"
    }

    fun decodeDiscoveries(text: String?): List<ArchivedDiscovery> = pieces(text).mapNotNull { piece ->
        val parts = piece.split(':')
        val id = uuid(parts.getOrNull(0)) ?: return@mapNotNull null
        val discovered = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
        val visited = parts.getOrNull(2)?.toLongOrNull() ?: discovered
        ArchivedDiscovery(id, Instant.ofEpochMilli(discovered), Instant.ofEpochMilli(visited), parts.getOrNull(3) == "1")
    }

    /** The time written with leading zeros to 13 digits, so it compares correctly as text (see the audit log). */
    fun stamp(time: Instant): String = time.toEpochMilli().coerceAtLeast(0L).toString().padStart(13, '0')

    private fun pieces(text: String?): List<String> = text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun uuid(text: String?): UUID? = text?.let { runCatching { UUID.fromString(it) }.getOrNull() }
}
