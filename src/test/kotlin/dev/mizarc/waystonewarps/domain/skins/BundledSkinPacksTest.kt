package dev.mizarc.waystonewarps.domain.skins

import dev.mizarc.waystonewarps.interaction.utils.BedrockTextures
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The skin packs that ship in the jar. A typo'd block only shows up at runtime as a warning and a skin that quietly
 * is not there, so every bundled pack is run through the real parser here.
 *
 * "Is this a real item" comes from the Bedrock texture table, which lists every vanilla item. A block that has no
 * item form (rare) would be reported here although the plugin accepts it; add it to [blocksWithoutItems] if so.
 */
class BundledSkinPacksTest {
    private val blocksWithoutItems = emptySet<String>()
    private val known = { name: String -> BedrockTextures.lookup(name.lowercase()) != null || name in blocksWithoutItems }
    private val parser = SkinPackParser(known, known)

    private val packFiles: List<File> by lazy {
        val dir = File(BundledSkinPacksTest::class.java.getResource("/skins/default.yml")!!.toURI()).parentFile
        dir.listFiles { f -> f.extension == "yml" }!!.sortedBy { it.name }
    }

    private fun packs(): List<SkinPack> = packFiles.map { file ->
        val warnings = mutableListOf<String>()
        val raw = MiniYaml.parse(file.readLines(Charsets.UTF_8))
        val pack = parser.parse(file.nameWithoutExtension, raw) { warnings += it }
        assertTrue(warnings.isEmpty(), "${file.name}: ${warnings.joinToString("; ")}")
        assertNotNull(pack, "${file.name} did not parse")
    }

    @Test
    fun everyBundledPackParsesWithoutAWarning() {
        assertTrue(packs().size >= 6, "expected the default pack and the five extras, found ${packFiles.map { it.name }}")
    }

    @Test
    fun everySkinIsFullyDefined() {
        for (pack in packs()) for (skin in pack.skins) {
            assertEquals(SkinPackParser.BLOCK_COUNT, skin.blocks.size, "${pack.id}/${skin.key}")
            assertTrue(skin.key.isNotBlank() && skin.key == skin.key.trim(), "${pack.id}/${skin.key}")
        }
    }

    @Test
    fun skinKeysAreUniqueAcrossAllBundledPacks() {
        val warnings = mutableListOf<String>()
        val all = packs()
        val catalog = SkinCatalog.build(all) { warnings += it }
        assertTrue(warnings.isEmpty(), warnings.joinToString("; "))
        assertEquals(all.sumOf { it.skins.size }, catalog.skins.size)
    }

    @Test
    fun everyBundledSkinCanBeFoundByItsKey() {
        val catalog = SkinCatalog.build(packs())
        for (skin in catalog.skins) assertEquals(skin, catalog.get(skin.key))
    }

    @Test
    fun packsWithAMainSlotKnowTheirSkinsByTheMainBlock() {
        // The 2nd block is the full block at the lodestone spot; it is the icon, the name and the SELF payment
        val withSlot = packs().filter { pack -> pack.skins.any { it.mainSlot != null } }
        assertTrue(withSlot.map { it.id }.containsAll(listOf("wood", "wool", "ores", "unique")), "found ${withSlot.map { it.id }}")
        for (pack in withSlot) for (skin in pack.skins) {
            assertEquals(1, skin.mainSlot, "${pack.id}/${skin.key}")
            assertEquals(skin.key, skin.blocks[1], "${pack.id}/${skin.key}: the key is the main block")
            assertEquals(skin.key, skin.icon, "${pack.id}/${skin.key}")
            assertEquals(SkinCost.self(skin.key), skin.cost, "${pack.id}/${skin.key}")
            assertEquals(skin.blocks[0], skin.blocks[2], "${pack.id}/${skin.key}: the two slivers match")
        }
    }

    @Test
    fun theConfigDefaultsPointAtRealPacksAndSkins() {
        val config = File(BundledSkinPacksTest::class.java.getResource("/config.yml")!!.toURI()).readLines(Charsets.UTF_8)
        val enabled = config.dropWhile { !it.startsWith("skin_packs:") }.drop(1)
            .takeWhile { it.trim().startsWith("- ") }.map { it.trim().removePrefix("- ").trim() }
        assertTrue(enabled.isNotEmpty(), "config.yml lists no skin_packs")
        val bundled = packs().associateBy { it.id }
        val missing = enabled.filter { it !in bundled }
        assertTrue(missing.isEmpty(), "config.yml enables packs that are not bundled: $missing")
        val defaultSkin = config.first { it.startsWith("default_waystone_skin:") }.substringAfter(":").trim()
        val catalog = SkinCatalog.build(enabled.map { bundled.getValue(it) })
        assertNotNull(catalog.get(defaultSkin), "default_waystone_skin '$defaultSkin' is not in an enabled pack")
    }
}

/**
 * Reads just enough YAML for the bundled packs: `key: value`, nested maps by indentation, `- item` lists and
 * `[a, b]` lists. It fails loudly on anything else, so a pack using other syntax needs this extended (or the test
 * given a real YAML library) rather than being silently misread.
 */
internal object MiniYaml {
    fun parse(lines: List<String>): Map<String, Any?> {
        val content = lines.filter { it.isNotBlank() && !it.trimStart().startsWith("#") }
        val (map, next) = block(content, 0, 0)
        require(next == content.size) { "unparsed YAML near: ${content[next]}" }
        return map
    }

    private fun indent(line: String) = line.length - line.trimStart().length

    private fun block(lines: List<String>, start: Int, level: Int): Pair<Map<String, Any?>, Int> {
        val map = LinkedHashMap<String, Any?>()
        var i = start
        while (i < lines.size && indent(lines[i]) == level) {
            val text = lines[i].trim()
            val colon = text.indexOf(':')
            require(colon > 0 && !text.startsWith("- ")) { "unsupported YAML line: $text" }
            val key = text.substring(0, colon).trim().trim('"', '\'')
            val value = text.substring(colon + 1).trim()
            i++
            if (value.isEmpty()) {
                if (i < lines.size && lines[i].trim().startsWith("- ")) {
                    val items = ArrayList<String>()
                    val listLevel = indent(lines[i])
                    while (i < lines.size && indent(lines[i]) == listLevel && lines[i].trim().startsWith("- ")) {
                        items += scalar(lines[i].trim().removePrefix("- "))
                        i++
                    }
                    map[key] = items
                } else if (i < lines.size && indent(lines[i]) > level) {
                    val (child, next) = block(lines, i, indent(lines[i]))
                    map[key] = child
                    i = next
                } else map[key] = null
            } else if (value.startsWith("[")) {
                map[key] = value.removePrefix("[").removeSuffix("]").split(',').map { scalar(it) }.filter { it.isNotEmpty() }
            } else {
                require(!value.startsWith("{") && !value.startsWith("|") && !value.startsWith(">")) { "unsupported YAML value: $text" }
                map[key] = scalar(value)
            }
        }
        require(i >= lines.size || indent(lines[i]) < level) { "bad indentation near: ${lines[i]}" }
        return map to i
    }

    private fun scalar(raw: String): String {
        val s = raw.trim()
        return if (s.length >= 2 && (s.first() == '"' && s.last() == '"' || s.first() == '\'' && s.last() == '\'')) s.substring(1, s.length - 1) else s
    }
}
