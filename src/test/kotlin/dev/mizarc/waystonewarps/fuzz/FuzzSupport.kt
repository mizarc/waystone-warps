package dev.mizarc.waystonewarps.fuzz

import java.util.Random

/** Loop-count multiplier: the nightly run sets `-Dww.repeat=50` (see S8a); a normal run uses 1. */
internal val fuzzRepeat: Int = System.getProperty("ww.repeat")?.toIntOrNull()?.coerceAtLeast(1) ?: 1

/** Fixed seeds: a failure message carries the seed, so the exact input can be rebuilt. */
internal val fuzzSeeds: List<Long> = listOf(1L, 7L, 42L, 2026L, 1209L)

/** Runs [body] [iterations] x `ww.repeat` times for every seed; each seed has its own [Random]. */
internal fun forEachSeed(iterations: Int, body: (Random, Long) -> Unit) {
    for (seed in fuzzSeeds) {
        val random = Random(seed)
        repeat(iterations * fuzzRepeat) { body(random, seed) }
    }
}

/** A random text of 0..[maxLen] chars drawn from [alphabet] (characters, so a lone surrogate is possible on purpose). */
internal fun randomText(random: Random, alphabet: String, maxLen: Int): String =
    buildString { repeat(random.nextInt(maxLen + 1)) { append(alphabet[random.nextInt(alphabet.length)]) } }

/** The text with every non-printable or non-ASCII char as `\uXXXX`, so a failure message is readable. */
internal fun String.escaped(): String = buildString {
    for (c in this@escaped) if (c in ' '..'~') append(c) else append("\\u").append(c.code.toString(16).padStart(4, '0'))
}

/** The standard failure message: seed plus the escaped input. */
internal fun why(seed: Long, input: String): String = "seed=$seed input='${input.escaped()}'"

/** Hostile characters for name and message tests: markers, braces, quotes, separators, whitespace, unicode, hex and code letters. */
internal const val HOSTILE = "%&\u00a7#{}'\"\\|:,;.-+*/ \t\n\u00e4\u4e2d\uD83D\uDE00aAfFkKrRxX0123456789_"
