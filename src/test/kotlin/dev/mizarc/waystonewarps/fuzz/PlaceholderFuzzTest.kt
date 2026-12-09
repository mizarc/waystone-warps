package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.interaction.localization.PlaceholderTemplate
import java.text.MessageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Seeded random input for PlaceholderTemplate: literal percent signs kept, output bounded, escaping survives MessageFormat. */
class PlaceholderFuzzTest {
    private val templateChars = "%%%ab c_{}'\n"

    @Test fun nothingKnownLeavesTheTemplateExactlyAsWritten() {
        forEachSeed(300) { random, seed ->
            val template = randomText(random, templateChars, 40)
            assertEquals(template, PlaceholderTemplate.expand(template) { null }, why(seed, template))
        }
    }

    @Test fun aSinglePercentSignIsLiteralAndNeverAsksForAValue() {
        val noPercent = HOSTILE.filter { it != '%' }
        forEachSeed(200) { random, seed ->
            val text = randomText(random, noPercent, 40)
            val at = random.nextInt(text.length + 1)
            val template = text.substring(0, at) + "%" + text.substring(at)
            val result = PlaceholderTemplate.expand(template) { error("asked for a value: " + why(seed, template)) }
            assertEquals(template, result, why(seed, template))
        }
    }

    @Test fun outputStaysWithinTheBoundWhenEveryTokenGetsAFiveCharacterValue() {
        forEachSeed(300) { random, seed ->
            val template = randomText(random, templateChars, 60)
            val out = PlaceholderTemplate.expand(template) { "VALUE" }
            assertTrue(out.length <= template.length * 2, "output grew too much: " + why(seed, template))
        }
    }

    @Test fun aValueThatLooksLikeATokenIsNotExpandedAgain() {
        assertEquals("%a%", PlaceholderTemplate.expand("%a%") { "%a%" })
        assertEquals("%b%%b%", PlaceholderTemplate.expand("%a%%a%") { "%b%" })
    }

    @Test fun escapedValuesWithoutBracesSurviveMessageFormat() {
        val noBraces = HOSTILE.filter { it != '{' && it != '}' }
        forEachSeed(300) { random, seed ->
            val value = randomText(random, noBraces, 30)
            val formatted = MessageFormat(PlaceholderTemplate.escapeForMessageFormat(value)).format(emptyArray<Any>())
            assertEquals(value, formatted, why(seed, value))
        }
    }

    @Test fun escapedValuesWithBracesAndQuotesSurviveMessageFormat() {
        for (value in listOf("{}", "{{", "}}", "}{", "{'}", "'{", "a{b}c'd")) {
            val formatted = MessageFormat(PlaceholderTemplate.escapeForMessageFormat(value)).format(emptyArray<Any>())
            assertEquals(value, formatted, "value=$value")
        }
    }
}
