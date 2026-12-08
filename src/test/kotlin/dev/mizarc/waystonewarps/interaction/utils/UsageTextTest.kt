package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.services.NoUsageStats
import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UsageTextTest {
    private val now = Instant.parse("2026-12-08T12:00:00Z")
    private val warpId = UUID.randomUUID()

    /** One waystone's numbers; everything else is answered by [NoUsageStats]. */
    private class OneWarp(
        override val enabled: Boolean,
        private val teleports: Long,
        private val last: Instant?
    ) : UsageStats by NoUsageStats {
        override fun teleportsOf(warpId: UUID): Long = teleports
        override fun lastUsedOf(warpId: UUID): Instant? = last
    }

    private val text = { key: String, args: List<String> -> "$key|${args.joinToString(",")}" }

    @Test
    fun nothingIsShownWhenTheStatisticsAreOff() {
        assertTrue(UsageText.lines(OneWarp(false, 12, now), warpId, now, text).isEmpty())
        assertTrue(UsageText.lines(NoUsageStats, warpId, now, text).isEmpty())
    }

    @Test
    fun aWaystoneWithoutTeleportsIsNeverUsed() {
        assertEquals(
            listOf("${LocalizationKeys.USAGE_NEVER}|"),
            UsageText.lines(OneWarp(true, 0, null), warpId, now, text)
        )
    }

    @Test
    fun theCountAndTheAgeAreShownAsStrings() {
        val last = now.minusSeconds(3 * 3600)
        assertEquals(
            listOf("${LocalizationKeys.USAGE_USED}|12345,${LocalizationKeys.TIME_AGO_HOURS}|3"),
            UsageText.lines(OneWarp(true, 12_345, last), warpId, now, text)
        )
    }

    @Test
    fun oneTeleportHasItsOwnWording() {
        val last = now.minusSeconds(10)
        assertEquals(
            listOf("${LocalizationKeys.USAGE_USED_ONCE}|${LocalizationKeys.TIME_AGO_NOW}|"),
            UsageText.lines(OneWarp(true, 1, last), warpId, now, text)
        )
    }

    @Test
    fun aCountWithoutATimeShowsTheCountAlone() {
        assertEquals(
            listOf("${LocalizationKeys.USAGE_USED_NO_TIME}|7"),
            UsageText.lines(OneWarp(true, 7, null), warpId, now, text)
        )
    }
}
