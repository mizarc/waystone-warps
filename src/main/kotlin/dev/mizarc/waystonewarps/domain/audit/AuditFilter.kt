package dev.mizarc.waystonewarps.domain.audit

import java.util.UUID

/**
 * Which audit entries a search wants. Every field that is set must match; a filter with nothing set matches
 * everything.
 *
 * @property warpId Only entries about this waystone.
 * @property warpIdPrefix Only entries about waystones whose id starts with this text (lower case, see [byIdPrefix]).
 * @property playerId Only entries where this player was the owner or the one who acted.
 */
data class AuditFilter(
    val warpId: UUID? = null,
    val warpIdPrefix: String? = null,
    val playerId: UUID? = null
) {
    fun matches(entry: AuditEntry): Boolean =
        (warpId == null || entry.warpId == warpId) &&
            (warpIdPrefix == null || entry.warpId.toString().startsWith(warpIdPrefix)) &&
            (playerId == null || entry.ownerId == playerId || entry.actorId == playerId)

    companion object {
        /** Matches every entry. */
        val ALL = AuditFilter()

        /** The shortest id start that is accepted, so a few typed letters do not match half the log. */
        const val MIN_PREFIX_LENGTH = 4

        /**
         * A filter for the waystone ids starting with [text], or null when [text] cannot be the start of an id (too
         * short, too long, or a character that is not hexadecimal or a dash). Only such text ever reaches a database
         * `LIKE`, so it holds no wildcard.
         */
        fun byIdPrefix(text: String): AuditFilter? {
            val prefix = text.trim().lowercase()
            if (prefix.length < MIN_PREFIX_LENGTH || prefix.length > 36) return null
            if (!prefix.all { it in '0'..'9' || it in 'a'..'f' || it == '-' }) return null
            return AuditFilter(warpIdPrefix = prefix)
        }
    }
}
