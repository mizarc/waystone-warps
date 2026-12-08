package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class AgeTextTest {
    private val now = Instant.parse("2026-12-08T12:00:00Z")

    private fun age(secondsAgo: Long) = AgeText.of(now.minusSeconds(secondsAgo), now)

    @Test
    fun underAMinuteIsJustNow() {
        assertEquals(AgeText.Unit.NOW, age(0).unit)
        assertEquals(AgeText.Unit.NOW, age(59).unit)
    }

    @Test
    fun aFutureTimeIsJustNowToo() {
        assertEquals(AgeText.Unit.NOW, AgeText.of(now.plusSeconds(500), now).unit)
    }

    @Test
    fun aMinuteUpToAnHourIsRoundedDownToMinutes() {
        assertEquals(1L, age(60).amount)
        assertEquals(AgeText.Unit.MINUTES, age(60).unit)
        assertEquals(59L, age(3_599).amount)
        assertEquals(AgeText.Unit.MINUTES, age(3_599).unit)
    }

    @Test
    fun anHourUpToADayIsRoundedDownToHours() {
        assertEquals(AgeText.Unit.HOURS, age(3_600).unit)
        assertEquals(1L, age(3_600).amount)
        assertEquals(23L, age(86_399).amount)
        assertEquals(AgeText.Unit.HOURS, age(86_399).unit)
    }

    @Test
    fun aDayOrMoreIsDays() {
        assertEquals(AgeText.Unit.DAYS, age(86_400).unit)
        assertEquals(1L, age(86_400).amount)
        assertEquals(400L, age(400L * 86_400 + 5).amount)
    }

    @Test
    fun theTextGetsTheRightKeyAndTheAmountAsAString() {
        val seen = mutableListOf<Pair<String, List<String>>>()
        val text = { key: String, args: List<String> -> seen += key to args; "$key" }
        AgeText.format(now.minusSeconds(10), now, text)
        AgeText.format(now.minusSeconds(5 * 60), now, text)
        AgeText.format(now.minusSeconds(3 * 3600), now, text)
        AgeText.format(now.minusSeconds(2000L * 86_400), now, text)
        assertEquals(
            listOf(
                LocalizationKeys.TIME_AGO_NOW to emptyList(),
                LocalizationKeys.TIME_AGO_MINUTES to listOf("5"),
                LocalizationKeys.TIME_AGO_HOURS to listOf("3"),
                LocalizationKeys.TIME_AGO_DAYS to listOf("2000")
            ),
            seen
        )
    }
}
