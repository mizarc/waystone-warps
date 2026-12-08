package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Duration
import java.time.Instant

/**
 * "3 h ago": how long ago something happened, rounded down to one unit (minutes, hours or days). Pure: the wording
 * comes from the [text] function the caller gives, so it is tested without a server. Anything under a minute, or
 * dated in the future (a clock that moved), is "just now".
 */
object AgeText {
    enum class Unit { NOW, MINUTES, HOURS, DAYS }

    class Age(val unit: Unit, val amount: Long)

    fun of(from: Instant, now: Instant): Age {
        val seconds = Duration.between(from, now).seconds
        return when {
            seconds < 60 -> Age(Unit.NOW, 0)
            seconds < 3_600 -> Age(Unit.MINUTES, seconds / 60)
            seconds < 86_400 -> Age(Unit.HOURS, seconds / 3_600)
            else -> Age(Unit.DAYS, seconds / 86_400)
        }
    }

    /**
     * The age as text. [text] turns a language key and its arguments into a message (the amount is passed as a String
     * so it never gets thousands separators).
     */
    fun format(from: Instant, now: Instant, text: (String, List<String>) -> String): String {
        val age = of(from, now)
        return when (age.unit) {
            Unit.NOW -> text(LocalizationKeys.TIME_AGO_NOW, emptyList())
            Unit.MINUTES -> text(LocalizationKeys.TIME_AGO_MINUTES, listOf(age.amount.toString()))
            Unit.HOURS -> text(LocalizationKeys.TIME_AGO_HOURS, listOf(age.amount.toString()))
            Unit.DAYS -> text(LocalizationKeys.TIME_AGO_DAYS, listOf(age.amount.toString()))
        }
    }
}
