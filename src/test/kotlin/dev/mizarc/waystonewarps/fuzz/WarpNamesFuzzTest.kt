package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.domain.warps.WarpNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Seeded random input for WarpNames: never throws, never grows without bound, plain text passes through. */
class WarpNamesFuzzTest {
    @Test fun fromTypedPlainAndToTypedNeverThrowAndFromTypedNeverMoreThanDoublesTheLength() {
        forEachSeed(300) { random, seed ->
            val typed = randomText(random, HOSTILE, 40)
            val stored = WarpNames.fromTyped(typed)
            assertTrue(stored.length <= typed.length * 2, "stored form too long: " + why(seed, typed))
            assertTrue(WarpNames.plain(stored).length <= stored.length, why(seed, stored))
            WarpNames.toTyped(stored)
            WarpNames.forBedrock(stored)
        }
    }

    @Test fun textWithoutCodeCharactersPassesThroughEveryConversionUnchanged() {
        val safe = HOSTILE.filter { it != '&' && it != '\u00a7' }
        forEachSeed(200) { random, seed ->
            val text = randomText(random, safe, 40)
            assertEquals(text, WarpNames.fromTyped(text), why(seed, text))
            assertEquals(text, WarpNames.plain(text), why(seed, text))
            assertEquals(text, WarpNames.toTyped(text), why(seed, text))
        }
    }

    @Test fun editingAStoredNameKeepsItUnlessALiteralAmpersandPrecedesACode() {
        val typedAlphabet = HOSTILE.filter { it != '\u00a7' }
        forEachSeed(300) { random, seed ->
            val stored = WarpNames.fromTyped(randomText(random, typedAlphabet, 40))
            if (stored.contains("&\u00a7")) return@forEachSeed // the known bug, pinned by the ignored test below
            assertEquals(stored, WarpNames.fromTyped(WarpNames.toTyped(stored)), why(seed, stored))
        }
    }

    @Test fun aColourCodeAfterALiteralAmpersandSurvivesEditing() {
        val stored = WarpNames.fromTyped("&&&6")
        assertEquals(stored, WarpNames.fromTyped(WarpNames.toTyped(stored)))
    }
}
