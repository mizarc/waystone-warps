package dev.mizarc.waystonewarps.release

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.io.File
import java.lang.reflect.Modifier
import java.text.MessageFormat
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertTrue

/** One rule per test over the shipped language files, on top of LanguageFilesTest; every failure names the locale and key. */
class LanguageDeepTest {
    private val locales = listOf("en", "zh_cn")

    /** Keys whose constant in LocalizationKeys is not used by the code yet (dead text kept for later); this list may only shrink. */
    private val unusedConstants = setOf("MENU_COMMON_ITEM_ERROR_NAME", "MENU_COMMON_ITEM_ERROR_LORE")

    private fun load(locale: String): Properties = Properties().also { p ->
        LanguageDeepTest::class.java.getResourceAsStream("/lang/defaults/$locale.properties")!!.reader(Charsets.UTF_8).use { p.load(it) }
    }

    private fun rawLines(locale: String): List<String> =
        LanguageDeepTest::class.java.getResourceAsStream("/lang/defaults/$locale.properties")!!.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.trimStart().startsWith("#") && '=' in it }

    private fun placeholders(text: String) = Regex("""\{(\d+)""").findAll(text).map { it.groupValues[1].toInt() }.toSet()

    private fun forEachMessage(check: (locale: String, key: String, text: String) -> String?) {
        val problems = ArrayList<String>()
        for (locale in locales) {
            val props = load(locale)
            for (key in props.stringPropertyNames().sorted()) check(locale, key, props.getProperty(key))?.let { problems += "$locale '$key': $it" }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun placeholdersAreNumberedFromZeroWithoutGaps() = forEachMessage { _, _, text ->
        val used = placeholders(text).sorted()
        if (used.isNotEmpty() && used != (0 until used.size).toList()) "uses $used, so an argument is skipped" else null
    }

    @Test
    fun everyMessageWithArgumentsCompilesAndFormatsAsMessageFormat() = forEachMessage { _, _, text ->
        val used = placeholders(text)
        if (used.isEmpty()) null else try {
            MessageFormat(text).format(Array<Any?>(used.max() + 1) { "x" })
            null
        } catch (e: IllegalArgumentException) {
            "does not compile: ${e.message}"
        }
    }

    @Test
    fun bracesAndAngleBracketsAreBalanced() = forEachMessage { _, _, text ->
        when {
            text.count { it == '{' } != text.count { it == '}' } -> "unbalanced { }"
            text.count { it == '<' } != text.count { it == '>' } -> "unbalanced < >"
            else -> null
        }
    }

    @Test
    fun noMessageUsesLegacyColourCodes() = forEachMessage { _, _, text ->
        if ('§' in text || Regex("&[0-9a-fk-or]", RegexOption.IGNORE_CASE).containsMatchIn(text)) "has a legacy colour code" else null
    }

    @Test
    fun noMessageIsBlankOrEndsInSpaces() {
        val problems = ArrayList<String>()
        for (locale in locales) for (line in rawLines(locale)) {
            val value = line.substringAfter('=')
            if (value.isBlank() || value != value.trimEnd()) problems += "$locale '${line.substringBefore('=').trim()}': blank or trailing space"
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun zhCnTranslatesEveryEnglishKey() {
        val missing = load("en").stringPropertyNames() - load("zh_cn").stringPropertyNames()
        assertTrue(missing.isEmpty(), "zh_cn.properties lacks these keys (add them, or allow-list a deferred translation here): ${missing.sorted()}")
    }

    @Test
    fun everyConstantInLocalizationKeysIsUsedByTheCode() {
        val names = LocalizationKeys::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }.map { it.name }
        val code = File("src/main/kotlin").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") && it.name != "LocalizationKeys.kt" }
            .joinToString("\n") { it.readText() }
        val unused = names.filter { !Regex("\\b$it\\b").containsMatchIn(code) }.toSet()
        assertTrue(names.size > 100, "found only ${names.size} constants; reflection on LocalizationKeys did not work")
        assertTrue((unused - unusedConstants).isEmpty(), "constants no code uses (delete them with their text, or use them): ${unused - unusedConstants}")
        assertTrue((unusedConstants - unused).isEmpty(), "now used, remove from the allow-list: ${unusedConstants - unused}")
    }
}
