package dev.mizarc.waystonewarps.infrastructure.localization

import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PlayerLocaleService
import dev.mizarc.waystonewarps.interaction.localization.ExternalPlaceholders
import dev.mizarc.waystonewarps.interaction.localization.MessageTemplateResolver
import dev.mizarc.waystonewarps.interaction.localization.TemplateResolver
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/** How messages are found, layered and formatted. Uses throwaway language folders, not the shipped files. */
class PropertiesLocalizationProviderTest {
    private val dataFolder: File = Files.createTempDirectory("lang-test").toFile().also { it.deleteOnExit() }
    private val player = UUID.randomUUID()
    private var playerLocale = "en"
    private var serverLanguage = "en"

    private fun write(kind: String, locale: String, vararg lines: String) {
        val file = File(dataFolder, "lang/$kind/$locale.properties")
        file.parentFile.mkdirs()
        file.writeText(lines.joinToString("\n"), Charsets.UTF_8)
    }

    private fun provider(): PropertiesLocalizationProvider {
        val config = object : ConfigService by TestConfig() { override fun getPluginLanguage() = serverLanguage }
        val locales = object : PlayerLocaleService { override fun getLocale(playerId: UUID) = playerLocale }
        return PropertiesLocalizationProvider(config, dataFolder, locales)
    }

    @Test
    fun overridesWinPerKeyAndTheRestStaysDefault() {
        write("defaults", "en", "a=default a", "b=default b")
        write("overrides", "en", "a=my a")
        val p = provider()
        assertEquals("my a", p.get(player, "a"))
        assertEquals("default b", p.get(player, "b"))
    }

    @Test
    fun aLanguageThatOnlyExistsAsAnOverrideIsUsable() {
        write("defaults", "en", "a=english")
        write("overrides", "tl", "a=tagalog")
        playerLocale = "tl"
        assertEquals("tagalog", provider().get(player, "a"))
    }

    @Test
    fun regionalLocaleFallsBackToItsLanguage() {
        write("defaults", "en", "a=english")
        playerLocale = "en_GB"
        assertEquals("english", provider().get(player, "a"))
    }

    @Test
    fun missingKeysFallBackToTheServerLanguageThenEnglish() {
        write("defaults", "en", "only_en=english", "both=english both")
        write("defaults", "de", "both=deutsch", "only_de=nur deutsch")
        write("defaults", "fr", "both=francais")
        playerLocale = "fr"
        serverLanguage = "de"
        val p = provider()
        assertEquals("francais", p.get(player, "both"))
        assertEquals("nur deutsch", p.get(player, "only_de"), "the server language comes before English")
        assertEquals("english", p.get(player, "only_en"))
    }

    @Test
    fun anUnknownLocaleStillGetsText() {
        write("defaults", "en", "a=english")
        playerLocale = "xx"
        assertEquals("english", provider().get(player, "a"))
    }

    @Test
    fun aKeyNobodyDefinesComesBackAsTheKeyItselfSoItIsVisibleAndNotBlank() {
        write("defaults", "en", "a=english")
        assertEquals("no.such.key", provider().get(player, "no.such.key"))
    }

    @Test
    fun argumentsAreFilledInAndDoubledApostrophesBecomeOne() {
        write("defaults", "en", "greet=Hello {0}, you have {1} warps", "quote=Don''t panic, {0}")
        val p = provider()
        assertEquals("Hello Sam, you have 3 warps", p.get(player, "greet", "Sam", 3))
        assertEquals("Don't panic, Sam", p.get(player, "quote", "Sam"))
    }

    @Test
    fun aMessageWithoutArgumentsIsReturnedExactlyAsWritten() {
        write("defaults", "en", "plain=It's fine", "braces={0} stays")
        val p = provider()
        assertEquals("It's fine", p.get(player, "plain"))
        assertEquals("{0} stays", p.get(player, "braces"))
    }

    @Test
    fun aBadPatternDoesNotCrashTheServer() {
        write("defaults", "en", "bad=Broken {0")
        assertEquals("Broken {0", provider().get(player, "bad", "x"))
    }

    @Test
    fun consoleMessagesUseTheServerLanguage() {
        write("defaults", "en", "a=english")
        write("defaults", "de", "a=deutsch")
        serverLanguage = "de"
        playerLocale = "en"
        assertEquals("deutsch", provider().getConsole("a"))
    }

    @Test
    fun reloadPicksUpEditedFiles() {
        write("defaults", "en", "a=before")
        val p = provider()
        assertEquals("before", p.get(player, "a"))
        write("defaults", "en", "a=after")
        p.reload()
        assertEquals("after", p.get(player, "a"))
    }

    @Test
    fun nonAsciiTextSurvivesBecauseFilesAreReadAsUtf8() {
        write("defaults", "zh_cn", "a=传送点 {0}")
        playerLocale = "zh_cn"
        assertEquals("传送点 家", provider().get(player, "a", "家"))
    }

    private fun withResolver(online: Boolean = true): PropertiesLocalizationProvider {
        val values = mapOf("v" to "it's {x}", "server_ip" to "1.2.3.4")
        return provider().also {
            it.templateResolver = MessageTemplateResolver(
                own = null,
                external = ExternalPlaceholders { _, token -> values[token] },
                isOnline = { online }
            )
        }
    }

    @Test
    fun placeholderValuesAreShownLiterallyWithAndWithoutArgs() {
        write("defaults", "en", "plain=Value: %v%", "args=Value: %v% for {0}", "quote=Don''t %v% {0}")
        val p = withResolver()
        assertEquals("Value: it's {x}", p.get(player, "plain"))
        assertEquals("Value: it's {x} for Sam", p.get(player, "args", "Sam"))
        assertEquals("Don't it's {x} Sam", p.get(player, "quote", "Sam"))
    }

    @Test
    fun aPlayerTypedArgumentIsNeverParsedAsAPlaceholder() {
        write("defaults", "en", "tp=Teleported to {0} (%server_ip%)")
        assertEquals("Teleported to %server_ip% (1.2.3.4)", withResolver().get(player, "tp", "%server_ip%"))
    }

    @Test
    fun noResolverOfflinePlayerAndConsoleKeepTheOldBehaviour() {
        write("defaults", "en", "a=Value: %v% {0}", "b=No percent {0}")
        assertEquals("Value: %v% Sam", provider().get(player, "a", "Sam"))
        assertEquals("Value: %v% Sam", withResolver(online = false).get(player, "a", "Sam"))
        assertEquals("Value: %v% Sam", withResolver().getConsole("a", "Sam"))
        assertEquals("No percent Sam", withResolver().get(player, "b", "Sam"))
    }

    @Test
    fun aResolverThatThrowsFallsBackToTheRawMessage() {
        write("defaults", "en", "a=Value: %v% {0}")
        val p = provider()
        p.templateResolver = TemplateResolver { _, _, _ -> error("boom") }
        assertEquals("Value: %v% Sam", p.get(player, "a", "Sam"))
    }
}
