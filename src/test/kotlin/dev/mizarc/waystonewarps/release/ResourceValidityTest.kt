package dev.mizarc.waystonewarps.release

import dev.mizarc.waystonewarps.domain.skins.MiniYaml
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bundled resource files (plugin.yml, skin packs, icons.yml, platform blocks) read as text, with no Bukkit lookups. */
class ResourceValidityTest {
    private val resources = File("src/main/resources")
    private val identifier = Regex("[A-Z][A-Z0-9_]*")
    private val pluginLines get() = File(resources, "plugin.yml").readLines()

    /** permission name to its field lines (`description`, `default`), from the indent-2 keys under `permissions:`. */
    private fun permissions(): Map<String, Map<String, String>> {
        val result = LinkedHashMap<String, MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        for (line in pluginLines.dropWhile { it != "permissions:" }.drop(1)) {
            if (Regex("^ {2}[^ #].*:\\s*$").matches(line)) current = LinkedHashMap<String, String>().also { result[line.trim().removeSuffix(":")] = it }
            else if (Regex("^ {4}(description|default):").containsMatchIn(line)) current?.put(line.trim().substringBefore(':'), line.substringAfter(':').trim())
        }
        return result
    }

    private fun packs(): Map<String, Map<String, Any?>> = File(resources, "skins").listFiles { f -> f.name.endsWith(".yml") }!!.sortedBy { it.name }
        .associate { it.name to MiniYaml.parse(it.readLines()) }

    @Suppress("UNCHECKED_CAST")
    private fun skinsOf(pack: Map<String, Any?>) = pack["skins"] as Map<String, Map<String, Any?>>

    @Test
    fun pluginYmlDeclaresNameMainApiVersionAndLibraries() {
        val top = pluginLines.filter { it.isNotEmpty() && !it.startsWith(" ") && !it.startsWith("#") }
        for (key in listOf("name:", "version:", "api-version:", "main:", "libraries:")) assertTrue(top.any { it.startsWith(key) }, "plugin.yml lacks $key")
        val main = top.first { it.startsWith("main:") }.substringAfter(':').trim()
        assertTrue(File("src/main/kotlin/" + main.replace('.', '/') + ".kt").isFile, "main class $main has no source file")
        val libraries = pluginLines.dropWhile { it != "libraries:" }.drop(1).takeWhile { it.startsWith("  - ") }.map { it.removePrefix("  - ").trim() }
        assertTrue(libraries.isNotEmpty() && libraries.all { it.split(':').size == 3 }, "libraries must be group:artifact:version, found $libraries")
    }

    @Test
    fun onlyOnePluginYmlLineStartsWithNameOrVersionBecauseTheBuildRewritesEvery() {
        for (key in listOf("name:", "version:")) assertEquals(1, pluginLines.count { it.trim().startsWith(key) }, "plugin.yml has several lines starting with $key")
    }

    @Test
    fun everyCommandThatIsDeclaredHasAUsage() {
        val lines = pluginLines.dropWhile { it != "commands:" }.drop(1).takeWhile { it.isEmpty() || it.startsWith(" ") }
        var command: String? = null
        val usage = HashSet<String>()
        val names = ArrayList<String>()
        for (line in lines) {
            if (Regex("^ {2}[^ #].*:\\s*$").matches(line)) { command = line.trim().removeSuffix(":"); names += command }
            else if (line.trim().startsWith("usage:")) command?.let { usage += it }
        }
        assertTrue((names.toSet() - usage).isEmpty(), "commands without usage: ${names.toSet() - usage}")
    }

    @Test
    fun everyPermissionHasADescriptionAndADefaultAndEveryChildIsDeclared() {
        val permissions = permissions()
        assertTrue(permissions.size > 20, "parsed only ${permissions.size} permissions")
        for ((name, fields) in permissions) {
            assertTrue(fields["description"].orEmpty().isNotBlank(), "$name has no description")
            assertTrue(fields["default"] in setOf("true", "false", "op", "not op"), "$name has default ${fields["default"]}")
        }
        val children = pluginLines.filter { Regex("^ {6}\\S+: (true|false)$").matches(it) }.map { it.trim().substringBefore(':') }
        assertTrue((children.toSet() - permissions.keys).isEmpty(), "children that are not declared: ${children.toSet() - permissions.keys}")
    }

    @Test
    fun everyBundledSkinKeyIsUniqueAcrossThePacks() {
        val keys = packs().flatMap { (file, pack) -> skinsOf(pack).keys.map { it to file } }
        val repeated = keys.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
        assertTrue(keys.size > 50 && repeated.isEmpty(), "found ${keys.size} skins; keys in more than one pack: $repeated")
    }

    @Test
    fun everySkinPackHasANameAnIconAndSkinsWithFiveBlocks() {
        for ((file, pack) in packs()) {
            assertTrue(pack["displayname"].toString().isNotBlank() && pack["icon"].toString().matches(identifier), "$file needs displayname and an upper-case icon")
            for ((key, skin) in skinsOf(pack)) assertEquals(5, (skin["blocks"] as? List<*>)?.size, "$file skin $key needs 5 blocks")
        }
    }

    @Test
    fun skinAndIconMaterialNamesAreUpperCaseIdentifiers() {
        val bad = ArrayList<String>()
        for ((file, pack) in packs()) for ((key, skin) in skinsOf(pack)) {
            val names = listOf(key, skin["icon"]).filterNotNull().map { it.toString() } + (skin["blocks"] as List<*>).map { it.toString() }
            names.filter { !it.matches(identifier) }.forEach { bad += "$file $key: $it" }
        }
        val icons = iconEntries()
        icons.filter { !it.second.matches(identifier) }.forEach { bad += "icons.yml ${it.first}: ${it.second}" }
        assertTrue(bad.isEmpty(), "not an upper-case material name: $bad")
    }

    private fun iconEntries(): List<Pair<String, String>> = File(resources, "icons.yml").readLines()
        .filter { it.isNotBlank() && !it.trimStart().startsWith("#") }.map { it.substringBefore(':').trim() to it.substringAfter(':').trim() }

    @Test
    fun iconsYmlKeysAreUniqueAndEveryValueIsFilled() {
        val entries = iconEntries()
        assertTrue(entries.size > 50, "parsed only ${entries.size} icons")
        assertTrue(entries.groupBy { it.first }.filterValues { it.size > 1 }.isEmpty(), "duplicate icon keys: ${entries.groupBy { it.first }.filterValues { it.size > 1 }.keys}")
        assertTrue(entries.all { it.first.isNotEmpty() && it.second.isNotEmpty() }, "an icon key or value is empty: ${entries.filter { it.second.isEmpty() }}")
    }

    @Test
    fun platformReplaceBlocksHasANonEmptyListWithoutDuplicates() {
        val lines = File(resources, "overrides/platform_replace_blocks.yml").readLines()
        assertTrue(lines.any { it.trim() == "blocks:" }, "no blocks: list")
        val blocks = lines.dropWhile { it.trim() != "blocks:" }.drop(1).filter { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }
        assertTrue(blocks.isNotEmpty(), "blocks: is empty")
        assertEquals(blocks.size, blocks.toSet().size, "duplicates: ${blocks.groupBy { it }.filterValues { it.size > 1 }.keys}")
        assertTrue(blocks.all { it.matches(identifier) }, "not material names: ${blocks.filter { !it.matches(identifier) }}")
    }
}
