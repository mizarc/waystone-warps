package dev.mizarc.waystonewarps.infrastructure.localization

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.lang.reflect.Modifier
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Checks the language files that ship in the jar. The plugin falls back to showing the raw key when a message is
 * missing, and MessageFormat silently mangles some apostrophes, so these mistakes are invisible until a player sees them.
 */
class LanguageFilesTest {
    private fun raw(locale: String): List<String> =
        LanguageFilesTest::class.java.getResourceAsStream("/lang/defaults/$locale.properties")!!
            .bufferedReader(Charsets.UTF_8).readLines()

    private fun load(locale: String): Properties =
        Properties().also { p -> LanguageFilesTest::class.java.getResourceAsStream("/lang/defaults/$locale.properties")!!
            .reader(Charsets.UTF_8).use { p.load(it) } }

    private fun keysIn(locale: String): List<String> =
        raw(locale).filter { it.isNotBlank() && !it.trimStart().startsWith("#") && '=' in it }.map { it.substringBefore('=').trim() }

    private fun codeKeys(): List<String> =
        LocalizationKeys::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .map { it.isAccessible = true; it.get(null) as String }

    private fun placeholders(pattern: String) = Regex("""\{(\d+)""").findAll(pattern).map { it.groupValues[1] }.toSet()

    private val locales = listOf("en", "zh_cn")

    @Test
    fun everyKeyTheCodeUsesHasAnEnglishMessage() {
        val en = load("en")
        val missing = codeKeys().filter { en.getProperty(it) == null }
        assertTrue(missing.isEmpty(), "in LocalizationKeys but not in en.properties: $missing")
    }

    @Test
    fun noEnglishMessageIsLeftOverWithoutAKeyInTheCode() {
        val unused = load("en").stringPropertyNames() - codeKeys().toSet()
        assertTrue(unused.isEmpty(), "in en.properties but not in LocalizationKeys (typo or dead text): $unused")
    }

    @Test
    fun noKeyIsDefinedTwiceInTheCodeOrInAFile() {
        val code = codeKeys()
        assertTrue(code.size == code.toSet().size, "duplicate constants: ${code.groupBy { it }.filterValues { it.size > 1 }.keys}")
        for (locale in locales) {
            val keys = keysIn(locale)
            val dupes = keys.groupBy { it }.filterValues { it.size > 1 }.keys
            assertTrue(dupes.isEmpty(), "$locale.properties defines these twice (the later one silently wins): $dupes")
        }
    }

    @Test
    fun translationsOnlyUseKeysEnglishHas() {
        val en = load("en").stringPropertyNames()
        for (locale in locales - "en") {
            val stray = load(locale).stringPropertyNames() - en
            assertTrue(stray.isEmpty(), "$locale.properties has keys English lacks (typo?): $stray")
        }
    }

    @Test
    fun translationsTakeTheSameArgumentsAsEnglish() {
        val en = load("en")
        for (locale in locales - "en") {
            val tr = load(locale)
            for (key in tr.stringPropertyNames()) {
                assertTrue(
                    placeholders(en.getProperty(key)) == placeholders(tr.getProperty(key)),
                    "$locale '$key' uses ${placeholders(tr.getProperty(key))} but English uses ${placeholders(en.getProperty(key))}"
                )
            }
        }
    }

    /**
     * A message given arguments goes through MessageFormat, where '' means one apostrophe and a lone ' starts quoted
     * text (so '{0}' prints the literal {0} instead of the name). A message given none is printed as written, so
     * there a doubled '' would show up twice. Messages with a placeholder must therefore double every apostrophe, and
     * messages without one must not.
     */
    @Test
    fun apostrophesFollowTheMessageFormatRules() {
        val problems = mutableListOf<String>()
        for (locale in locales) {
            val props = load(locale)
            for (key in props.stringPropertyNames().sorted()) {
                val text = props.getProperty(key)
                if (placeholders(text).isNotEmpty()) {
                    if ("'" in text.replace("''", "")) problems += "$locale '$key' has a single ' next to a placeholder: $text"
                } else if ("''" in text) {
                    problems += "$locale '$key' has '' but no placeholder, so it prints doubled: $text"
                }
            }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun noMessageIsBlank() {
        for (locale in locales) {
            val props = load(locale)
            val blank = props.stringPropertyNames().filter { props.getProperty(it).isBlank() }
            assertTrue(blank.isEmpty(), "$locale has blank messages: $blank")
        }
    }
}
