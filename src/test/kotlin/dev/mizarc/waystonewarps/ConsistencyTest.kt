package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Typos nobody sees until runtime: an icon key that icons.yml lacks, a permission that plugin.yml never declares, a
 * config key that config.yml does not contain. These read the sources and resources straight from the project folder
 * (Gradle runs the tests there).
 */
class ConsistencyTest {
    private val code: String by lazy {
        val root = File("src/main/kotlin")
        assertTrue(root.isDirectory, "src/main/kotlin not found; the tests must run from the project folder")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
    }

    private fun resource(name: String): List<String> {
        val file = File("src/main/resources/$name")
        assertTrue(file.isFile, "$name not found")
        return file.readLines()
    }

    // --- icons.yml ---------------------------------------------------------------------------------------------

    private fun icons(): Map<String, String> {
        val line = Regex("^([a-z0-9_.]+):\\s*(\\S+)")
        return resource("icons.yml").mapNotNull { line.find(it) }.associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun everyIconKeyTheCodeNamesExistsInIconsYml() {
        val call = Regex("MenuIcons\\.(item|material|texture)\\(")
        val key = Regex("\"([a-z0-9_]+(?:\\.[a-z0-9_]+)+)\"")
        val used = code.lines().filter { call.containsMatchIn(it) }
            .flatMap { line -> key.findAll(line).map { it.groupValues[1] }.toList() }.toSet()
        assertTrue(used.size > 20, "found only ${used.size} icon keys, the scan is probably broken")
        val missing = used.filter { it !in icons() }
        assertTrue(missing.isEmpty(), "used in code but missing from icons.yml: $missing")
    }

    @Test
    fun everyIconValueLooksLikeAnItemName() {
        val bad = icons().filter { !Regex("(minecraft:)?[A-Za-z0-9_]+").matches(it.value) }
        assertTrue(bad.isEmpty(), "icons.yml values that are not item names: $bad")
    }

    // --- permissions -------------------------------------------------------------------------------------------

    /** Used as a prefix with a number added at runtime (for example `waystonewarps.warp_limit.5`), so plugin.yml cannot list them. */
    private val numberedPermissions = setOf(
        "waystonewarps.teleport_cooldown", "waystonewarps.teleport_cooldown.*",
        "waystonewarps.teleport_cost", "waystonewarps.teleport_cost.*",
        "waystonewarps.teleport_timer", "waystonewarps.teleport_timer.*",
        "waystonewarps.warp_limit"
    )

    private fun permissionsInCode() = Regex("\"(waystonewarps\\.[a-zA-Z0-9_.*-]+)\"").findAll(code).map { it.groupValues[1] }.toSet()

    private fun permissionsInPluginYml(): Set<String> {
        val line = Regex("^\\s+(waystonewarps\\.[a-zA-Z0-9_.*-]+):")
        return resource("plugin.yml").mapNotNull { line.find(it) }.map { it.groupValues[1] }.toSet()
    }

    @Test
    fun everyPermissionTheCodeChecksIsDeclaredInPluginYml() {
        val declared = permissionsInPluginYml()
        assertTrue(declared.size > 10, "found only ${declared.size} permissions in plugin.yml, the scan is probably broken")
        val undeclared = permissionsInCode() - declared - numberedPermissions
        assertTrue(undeclared.isEmpty(), "checked in code but not declared in plugin.yml: $undeclared")
    }

    @Test
    fun everyDeclaredPermissionIsUsedByTheCode() {
        val unused = permissionsInPluginYml().filter { !it.endsWith("*") } - permissionsInCode()
        assertTrue(unused.isEmpty(), "declared in plugin.yml but never checked in code: $unused")
    }

    // --- config.yml --------------------------------------------------------------------------------------------

    /** `waystone_skins` is the old key that SkinPackMigration reads; `teleport_cost_worlds` is an optional section that ships commented out. */
    private val optionalConfigKeys = setOf("waystone_skins", "teleport_cost_worlds")

    private fun configKeys(): Set<String> {
        val stack = ArrayList<Pair<Int, String>>()
        val keys = mutableSetOf<String>()
        val keyLine = Regex("^(\\s*)([A-Za-z0-9_\\-]+):")
        for (line in resource("config.yml")) {
            val trimmed = line.trimStart()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) continue
            val match = keyLine.find(line) ?: continue
            val indent = match.groupValues[1].length
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.size - 1)
            stack.add(indent to match.groupValues[2])
            keys += stack.joinToString(".") { it.second }
        }
        return keys
    }

    @Test
    fun everyConfigKeyTheCodeReadsIsInConfigYml() {
        val read = Regex("\\b[cC]onfig\\w*\\.(?:getString|getInt|getBoolean|getDouble|getLong|getStringList|getConfigurationSection|isSet|contains)\\(\"([^\"]+)\"")
        // Keys built at runtime ("integrations.$key.enabled") are checked by everyIntegrationHasAnEnabledSwitchInConfigYml
        val used = read.findAll(code).map { it.groupValues[1] }.filter { '$' !in it }.toSet()
        assertTrue(used.size > 20, "found only ${used.size} config keys, the scan is probably broken")
        val missing = used - configKeys() - optionalConfigKeys
        assertTrue(missing.isEmpty(), "read in code but missing from config.yml: $missing")
    }

    @Test
    fun everyIntegrationHasAnEnabledSwitchInConfigYml() {
        val entry = Regex("IntegrationEntry\\(\\s*\"([^\"]+)\"\\s*,\\s*\"([^\"]+)\"")
        val entries = entry.findAll(code).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertTrue(entries.size >= 4, "found only $entries, the scan is probably broken")
        val keys = configKeys()
        val missing = entries.map { it.second }.filter { "integrations.$it.enabled" !in keys }
        assertTrue(missing.isEmpty(), "integrations without an `enabled` switch in config.yml: $missing")
    }

    @Test
    fun everyMapSectionHasEveryCommonKey() {
        val keys = configKeys()
        val maps = Regex("IntegrationEntry\\(\\s*\"[^\"]+\"\\s*,\\s*\"(maps\\.[^\"]+)\"").findAll(code).map { it.groupValues[1] }.toList()
        assertTrue(maps.size >= 4, "found only $maps, the scan is probably broken")
        val missing = maps.flatMap { map ->
            dev.mizarc.waystonewarps.infrastructure.integrations.maps.MapSettings.COMMON_KEYS
                .map { "integrations.$map.$it" }.filter { it !in keys }
        }
        assertTrue(missing.isEmpty(), "map sections missing shared keys: $missing")
    }
}
