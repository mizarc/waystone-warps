package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A plugin the code looks up at startup has to be in `softdepend`, or the server may enable this plugin first and the
 * lookup finds nothing (no economy, no world groups). Reads the sources and plugin.yml from the project folder.
 */
class PluginSoftdependTest {
    private val code: String by lazy {
        val root = File("src/main/kotlin")
        assertTrue(root.isDirectory, "src/main/kotlin not found; the tests must run from the project folder")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.joinToString("\n") { it.readText() }
    }

    private fun softdepend(): Set<String> {
        val line = File("src/main/resources/plugin.yml").readLines().firstOrNull { it.startsWith("softdepend:") }
        assertTrue(line != null, "plugin.yml has no softdepend line")
        return line.substringAfter("[").substringBefore("]").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    @Test
    fun everyPluginTheCodeLooksUpIsListedAsASoftDependency() {
        val looked = Regex("(?:getPlugin|isPluginEnabled)\\(\\s*\"([^\"]+)\"\\s*\\)").findAll(code).map { it.groupValues[1] }.toSet() +
            // the integrations in IntegrationRegistry name their plugin in the first argument of IntegrationEntry
            Regex("IntegrationEntry\\(\\s*\"([^\"]+)\"").findAll(code).map { it.groupValues[1] }.toSet()
        assertTrue(looked.size >= 4, "found only $looked, the scan is probably broken")
        val missing = looked - softdepend()
        assertTrue(missing.isEmpty(), "looked up in code but missing from softdepend in plugin.yml: $missing")
    }
}
