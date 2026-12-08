package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Instant
import java.util.UUID

/**
 * The "Used 12 times, last 3 h ago" line of a waystone's menu. Pure: the wording comes from the [text] function the
 * caller gives (language key and arguments in, message out), so it is tested without a server. The numbers are passed
 * as Strings so they never get thousands separators.
 */
object UsageText {
    /** The lines to show for [warpId]: none at all when the usage statistics are off, otherwise exactly one. */
    fun lines(stats: UsageStats, warpId: UUID, now: Instant, text: (String, List<String>) -> String): List<String> {
        if (!stats.enabled) return emptyList()
        val teleports = stats.teleportsOf(warpId)
        if (teleports <= 0) return listOf(text(LocalizationKeys.USAGE_NEVER, emptyList()))

        // A count without a time happens when the time was not saved (older rows): show the count alone
        val lastUsed = stats.lastUsedOf(warpId)
            ?: return listOf(text(LocalizationKeys.USAGE_USED_NO_TIME, listOf(teleports.toString())))
        val ago = AgeText.format(lastUsed, now, text)
        return if (teleports == 1L) {
            listOf(text(LocalizationKeys.USAGE_USED_ONCE, listOf(ago)))
        } else {
            listOf(text(LocalizationKeys.USAGE_USED, listOf(teleports.toString(), ago)))
        }
    }
}
