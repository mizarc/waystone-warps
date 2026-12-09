package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.infrastructure.update.ReleaseVersion
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Seeded random versions for ReleaseVersion: parse never throws, isNewer is a strict order (antisymmetric, irreflexive, transitive). */
class VersionFuzzTest {
    private fun version(random: Random): String {
        val numbers = List(1 + random.nextInt(4)) { random.nextInt(4) }.joinToString(".")
        val prefix = listOf("", "v", "V")[random.nextInt(3)]
        val suffix = listOf("", "", "-beta.1", "-rc.2", "+build5", "-", "-SNAPSHOT")[random.nextInt(7)]
        return prefix + numbers + suffix
    }

    @Test fun parseNeverThrowsAndAWellFormedVersionGivesItsNumbers() {
        forEachSeed(400) { random, seed ->
            val text = randomText(random, "vV0123456789.-+ beta\n\u00e4", 14)
            val parsed = ReleaseVersion.parse(text)
            if (parsed != null) assertTrue(parsed.isNotEmpty() && parsed.all { it >= 0 }, why(seed, text))
            ReleaseVersion.isPreRelease(text)
            val numbers = List(1 + random.nextInt(4)) { random.nextInt(300) }
            val good = listOf("", "v")[random.nextInt(2)] + numbers.joinToString(".") + listOf("", "-beta.1", "+x")[random.nextInt(3)]
            assertEquals(numbers, ReleaseVersion.parse(good), why(seed, good))
            assertNull(ReleaseVersion.parse(numbers.joinToString(".") + "99999999999"), why(seed, good))
        }
    }

    @Test fun isNewerIsAStrictOrderAndGarbageIsNeverNewer() {
        forEachSeed(300) { random, seed ->
            val a = version(random); val b = version(random); val c = version(random)
            val ctx = "seed=$seed a=$a b=$b c=$c"
            assertFalse(ReleaseVersion.isNewer(a, a), "irreflexive: $ctx")
            assertFalse(ReleaseVersion.isNewer(a, b) && ReleaseVersion.isNewer(b, a), "antisymmetric: $ctx")
            if (ReleaseVersion.isNewer(a, b) && ReleaseVersion.isNewer(b, c)) assertTrue(ReleaseVersion.isNewer(a, c), "transitive: $ctx")
            val junk = randomText(random, "xyz!? \n", 8) + "?"
            assertNull(ReleaseVersion.parse(junk), why(seed, junk))
            assertFalse(ReleaseVersion.isNewer(a, junk) || ReleaseVersion.isNewer(junk, a), "garbage compared: " + why(seed, junk))
            assertNotNull(ReleaseVersion.parse(a), "generator made an unreadable version: $ctx")
        }
    }
}
