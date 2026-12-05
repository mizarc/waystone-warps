package dev.mizarc.waystonewarps.interaction.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextWrapTest {
    @Test
    fun linesBreakBetweenWordsAndNeverExceedTheLimit() {
        val lines = wrapText("the quick brown fox jumps over the lazy dog", 15)
        assertEquals(listOf("the quick brown", "fox jumps over", "the lazy dog"), lines)
        assertTrue(lines.all { it.length <= 15 })
    }

    @Test
    fun aLineMayBeExactlyTheLimit() {
        assertEquals(listOf("abcde fghij"), wrapText("abcde fghij", 11))
        assertEquals(listOf("abcde", "fghij"), wrapText("abcde fghij", 10))
    }

    @Test
    fun aWordLongerThanTheLimitStaysWholeOnItsOwnLine() {
        assertEquals(listOf("hi", "extraordinarily", "ok"), wrapText("hi extraordinarily ok", 6))
    }

    @Test
    fun extraSpacesAreCollapsedAndBlankTextGivesNoLines() {
        assertEquals(listOf("a b c"), wrapText("  a   b  c ", 20))
        assertTrue(wrapText("", 10).isEmpty())
        assertTrue(wrapText("    ", 10).isEmpty())
    }
}
