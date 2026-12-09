package dev.mizarc.waystonewarps.release

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The version numbers that must agree before a release: gradle.properties, CHANGELOG, config_version, plugin.yml. */
class ReleaseConsistencyTest {
    private fun read(path: String): String {
        val file = File(path)
        assertTrue(file.isFile, "$path not found; the tests must run from the project folder")
        return file.readText()
    }

    private val projectVersion get() = Regex("^projectVersion=(.+)$", RegexOption.MULTILINE).find(read("gradle.properties"))!!.groupValues[1].trim()

    @Test
    fun theProjectVersionIsTheNewestReleaseInTheChangelog() {
        val newest = Regex("^## \\[([^\\]]+)\\]", RegexOption.MULTILINE).findAll(read("CHANGELOG.md"))
            .map { it.groupValues[1] }.first { !it.equals("Unreleased", ignoreCase = true) }
        assertEquals(projectVersion, newest, "gradle.properties projectVersion and the newest '## [x.y.z]' in CHANGELOG.md differ")
    }

    @Test
    fun theProjectVersionLooksLikeSemver() {
        assertTrue(Regex("\\d+\\.\\d+\\.\\d+(-[0-9A-Za-z.]+)?").matches(projectVersion), "projectVersion '$projectVersion'")
    }

    @Test
    fun configVersionIsWrittenOnceAndIsNotBelowTheLatestMigration() {
        val versions = Regex("^config_version:\\s*(\\d+)\\s*$", RegexOption.MULTILINE).findAll(read("src/main/resources/config.yml")).toList()
        assertEquals(1, versions.size, "config.yml must have exactly one config_version line")
        val configVersion = versions[0].groupValues[1].toInt()
        val integration = Regex("const val VERSION = (\\d+)").find(read("src/main/kotlin/dev/mizarc/waystonewarps/infrastructure/config/IntegrationConfigMigration.kt"))!!
            .groupValues[1].toInt()
        val migrator = read("src/main/kotlin/dev/mizarc/waystonewarps/infrastructure/config/ConfigMigrator.kt")
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "") // the doc example is not a migration
        val steps = Regex("Migration\\((\\d+|IntegrationConfigMigration\\.VERSION),").findAll(migrator)
            .map { it.groupValues[1].toIntOrNull() ?: integration }.toList()
        assertTrue(steps.isNotEmpty(), "found no Migration( entries in ConfigMigrator")
        assertEquals(steps.sorted(), steps, "MIGRATIONS must be listed in ascending order")
        assertEquals(steps.size, steps.toSet().size, "two migrations share a version: $steps")
        assertTrue(configVersion >= steps.max(), "config_version $configVersion is below the newest migration ${steps.max()}; the migration would never run")
    }

    @Test
    fun pluginYmlKeepsTheVersionPlaceholderTheBuildReplaces() {
        val line = read("src/main/resources/plugin.yml").lines().first { it.startsWith("version:") }
        assertEquals("version: 0.0.0-PLACEHOLDER", line.trim(), "plugin.yml version is rewritten by processResources; keep the placeholder")
        assertTrue("startsWith(\"version:\")" in read("build.gradle.kts"), "build.gradle.kts no longer rewrites the plugin.yml version line")
    }
}
