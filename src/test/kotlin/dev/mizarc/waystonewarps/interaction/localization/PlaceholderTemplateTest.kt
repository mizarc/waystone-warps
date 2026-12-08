package dev.mizarc.waystonewarps.interaction.localization

import java.text.MessageFormat
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaceholderTemplateTest {
    private val known = mapOf("a" to "1", "b" to "2", "x" to "%a%")
    private fun expand(s: String) = PlaceholderTemplate.expand(s) { known[it] }

    @Test fun plainTextIsUntouched() = assertEquals("hello", expand("hello"))
    @Test fun replacesAKnownToken() = assertEquals("n=1!", expand("n=%a%!"))
    @Test fun adjacentTokens() = assertEquals("12", expand("%a%%b%"))
    @Test fun unknownTokenStaysAsWritten() = assertEquals("%zzz% 1", expand("%zzz% %a%"))
    @Test fun unclosedPercentIsLiteral() = assertEquals("50% off", expand("50% off"))
    @Test fun whitespaceTokenIsLiteral() = assertEquals("100% sure and 5% more", expand("100% sure and 5% more"))
    @Test fun emptyTokenIsLiteral() = assertEquals("a%%b", expand("a%%b"))
    @Test fun tooLongTokenIsLiteral() {
        val long = "%" + "a".repeat(70) + "%"
        assertEquals(long, expand(long))
    }
    @Test fun literalPercentBeforeATokenStillFindsIt() = assertEquals("5% 1", expand("5% %a%"))
    @Test fun valuesAreNotRescanned() = assertEquals("%a%", expand("%x%"))

    @Test fun escapeRoundTripsThroughMessageFormat() {
        val value = "it's {x}"
        val pattern = "Hi " + PlaceholderTemplate.escapeForMessageFormat(value) + " {0}"
        assertEquals("Hi it's {x} Z", MessageFormat.format(pattern, "Z"))
    }
    @Test fun escapeLeavesPlainTextAlone() = assertEquals("abc", PlaceholderTemplate.escapeForMessageFormat("abc"))
}
