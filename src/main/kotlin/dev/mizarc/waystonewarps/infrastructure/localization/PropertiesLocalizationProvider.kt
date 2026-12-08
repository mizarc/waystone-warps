package dev.mizarc.waystonewarps.infrastructure.localization

import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PlayerLocaleService
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.localization.TemplateResolver
import java.io.File
import java.text.MessageFormat
import java.util.Locale
import java.util.Properties
import java.util.UUID
import java.util.logging.Logger

class PropertiesLocalizationProvider(private val config: ConfigService,
private val dataFolder: File,
private val playerLocaleService: PlayerLocaleService
): LocalizationProvider {
    @Volatile
    private var languages: Map<String, Properties> = emptyMap()
    private val baseDefaultLanguageCode = "en"
    private val logger = Logger.getLogger("WaystoneWarps")

    /** Expands `%placeholders%` in player messages before formatting. Null = off (the default). */
    @Volatile
    var templateResolver: TemplateResolver? = null

    init {
        loadLayeredProperties()
    }

    override fun reload() {
        loadLayeredProperties()
    }

    override fun get(playerId: UUID, key: String, vararg args: Any?): String {
        val locale = playerLocaleService.getLocale(playerId)
        return fetchMessageString(locale, playerId, key, *args)

    }

    override fun getConsole(key: String, vararg args: Any?): String {
        return fetchMessageString(config.getPluginLanguage(), null, key, *args)
    }

    private fun fetchMessageString(locale: String, playerId: UUID?, key: String, vararg args: Any?): String {
        // Try to get the string from the exact requested language code first
        languages[locale]?.getProperty(key)?.let { pattern ->
            return formatPattern(pattern, key, playerId, *args)
        }

        // If not found, try the base language (e.g., "en" from "en_UK")
        val requestedLocale = Locale.forLanguageTag(locale.replace('_', '-'))
        val baseLanguage = requestedLocale.language
        
        if (baseLanguage != locale && baseLanguage.isNotEmpty()) {
            languages[baseLanguage]?.getProperty(key)?.let { pattern ->
                return formatPattern(pattern, key, playerId, *args)
            }
        }

        // If still not found, try the server's configured default language
        val defaultLang = config.getPluginLanguage()
        if (defaultLang != locale && defaultLang != baseLanguage) {
            languages[defaultLang]?.getProperty(key)?.let { pattern ->
                return formatPattern(pattern, key, playerId, *args)
            }
        }

        // If still not found, try the hardcoded base default language ("en")
        if (defaultLang != baseDefaultLanguageCode && baseLanguage != baseDefaultLanguageCode) {
            languages[baseDefaultLanguageCode]?.getProperty(key)?.let { pattern ->
                return formatPattern(pattern, key, playerId, *args)
            }
        }

        // If we get here, the key wasn't found in any of the fallback languages
        return key
    }

    private fun formatPattern(pattern: String, key: String, playerId: UUID?, vararg args: Any?): String {
        // Placeholders are expanded BEFORE the args are substituted, so player-typed args are never parsed.
        val source = expandPlaceholders(pattern, key, playerId, args.isNotEmpty())
        return try {
            if (args.isNotEmpty()) {
                // If arguments are provided (the args array is not null and not empty), attempt to format the string.
                MessageFormat.format(source, *args)
            } else {
                // If no arguments were provided to the vararg, just return the raw pattern string.
                source
            }
        } catch (_: IllegalArgumentException) {
            // Handle potential formatting errors (e.g., incorrect number/type of args for placeholders).
            logger.warning("Failed to format localization key '$key' with arguments: ${args.joinToString()}")
            pattern
        } catch (e: Exception) {
            // Catch any other unexpected exceptions during formatting.
            logger.warning(
                "An unexpected error occurred while formatting localization with arguments: " +
                        "${args.joinToString()} - ${e.message}"
            )
            pattern
        }
    }

    private fun expandPlaceholders(pattern: String, key: String, playerId: UUID?, hasArgs: Boolean): String {
        val resolver = templateResolver
        if (resolver == null || playerId == null || pattern.indexOf('%') < 0) return pattern
        return try {
            resolver.resolve(playerId, pattern, hasArgs)
        } catch (e: Exception) {
            logger.warning("Failed to expand placeholders in localization key '$key': ${e.message}")
            pattern
        }
    }

    // Private function to handle the layered loading process
    private fun loadLayeredProperties() {
        val langFolder = File(dataFolder, "lang")
        val defaultsFolder = File(langFolder, "defaults")
        val overridesFolder = File(langFolder, "overrides")

        // Find all language codes present in the defaults and overrides folders
        val availableLanguages = findAvailableLanguages(defaultsFolder, overridesFolder)
        val loaded = mutableMapOf<String, Properties>()

        availableLanguages.forEach { locale ->
            val properties = Properties()

            // Layer 1: If the requested language is different from base, load its default version
            val specificDefaultFile = File(defaultsFolder, "$locale.properties")
            if (specificDefaultFile.exists()) {
                try {
                    specificDefaultFile.reader(Charsets.UTF_8).use { properties.load(it) }
                } catch (_: Exception) {
                    logger.warning("Failed to load default language file for $locale")
                }
            }

            // Layer 2: Load the override language file
            val overrideFile = File(overridesFolder, "$locale.properties")
            if (overrideFile.exists()) {
                try {
                    overrideFile.reader(Charsets.UTF_8).use { properties.load(it) }
                } catch (_: Exception) {
                    logger.warning("Failed to load override language file for $locale")
                }
            }

            loaded[locale] = properties
        }

        // Swap in the finished set in one go so lookups never see a half-loaded state
        languages = loaded
    }

    private fun findAvailableLanguages(defaultsFolder: File, overridesFolder: File): Set<String> {
        val codes = mutableSetOf<String>()

        // Scan defaults folder for .properties files
        defaultsFolder.listFiles { file -> file.isFile && file.extension == "properties" }?.forEach { file ->
            codes.add(file.nameWithoutExtension)
        }

        // Scan overrides folder for .properties files
        // Overrides might introduce new language codes or just override existing ones
        overridesFolder.listFiles { file -> file.isFile && file.extension == "properties" }?.forEach { file ->
            codes.add(file.nameWithoutExtension)
        }

        return codes
    }
}
