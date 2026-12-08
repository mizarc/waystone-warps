package dev.mizarc.waystonewarps

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * PlaceholderAPI is optional, so its classes (`me.clip...`) may only be named inside the integration package. Anything
 * else that imports them would fail to load on a server without PlaceholderAPI.
 */
class PlaceholderApiIsolationTest {
    @Test
    fun onlyTheIntegrationPackageImportsPlaceholderApiClasses() {
        val root = File("src/main/kotlin")
        assertTrue(root.isDirectory, "src/main/kotlin not found; the tests must run from the project folder")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file -> file.readLines().any { it.trimStart().startsWith("import me.clip.") } }
            .map { it.invariantSeparatorsPath }
            .filter { !it.contains("/infrastructure/integrations/placeholderapi/") }
            .toList()
        assertTrue(offenders.isEmpty(), "PlaceholderAPI imported outside its integration package: $offenders")
    }
}
