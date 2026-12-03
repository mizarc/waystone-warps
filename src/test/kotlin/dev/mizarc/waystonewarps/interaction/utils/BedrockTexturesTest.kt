package dev.mizarc.waystonewarps.interaction.utils

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BedrockTexturesTest {
    @Test
    fun parseSkipsCommentsBlankAndMalformedLines() {
        val table = BedrockTextures.parse(
            sequenceOf("# comment", "", "stone\ttextures/blocks/stone", "no_tab_here", "a\tb\tc", "\tpath", "id\t")
        )
        assertEquals(mapOf("stone" to "textures/blocks/stone"), table)
    }

    @Test
    fun lookupAcceptsNamespacedAndPlainIds() {
        assertEquals("textures/blocks/stone", BedrockTextures.lookup("stone"))
        assertEquals("textures/blocks/stone", BedrockTextures.lookup("minecraft:stone"))
        assertEquals("textures/blocks/stone", BedrockTextures.lookup("STONE"))
        assertNull(BedrockTextures.lookup("definitely_not_an_item"))
    }

    @Test
    fun irregularBedrockNamesAreResolved() {
        assertEquals("textures/items/bucket_empty", BedrockTextures.lookup("bucket"))
        assertEquals("textures/items/gold_axe", BedrockTextures.lookup("golden_axe"))
        assertEquals("textures/items/door_wood", BedrockTextures.lookup("oak_door"))
        assertEquals("textures/items/bed_white", BedrockTextures.lookup("white_bed"))
        assertEquals("textures/items/dye_powder_red", BedrockTextures.lookup("red_dye"))
        assertEquals("textures/items/record_13", BedrockTextures.lookup("music_disc_13"))
        assertEquals("textures/blocks/lodestone_top", BedrockTextures.lookup("lodestone"))
        // The melon block must not pick up the melon slice's item texture.
        assertEquals("textures/blocks/melon_top", BedrockTextures.lookup("melon"))
    }

    @Test
    fun bundledTableIsComplete() {
        assertTrue(BedrockTextures.size > 1500, "table has ${BedrockTextures.size} items")
    }

    @Test
    fun everyPathLooksLikeABedrockTexture() {
        val table = BedrockTextures.parse(
            BedrockTextures::class.java.getResourceAsStream("/bedrock_textures.tsv")!!
                .bufferedReader(Charsets.UTF_8).readLines().asSequence()
        )
        for ((id, path) in table) {
            assertTrue(path.startsWith("textures/"), "$id -> $path")
            assertTrue(path.none { it.isWhitespace() || it == '\\' } && !path.endsWith(".png"), "$id -> $path")
        }
    }

    /** Every default menu icon needs a Bedrock image; this fails if icons.yml gains an item the table lacks. */
    @Test
    fun everyDefaultMenuIconHasABedrockTexture() {
        val icons = BedrockTexturesTest::class.java.getResourceAsStream("/icons.yml")!!
            .bufferedReader(Charsets.UTF_8).readLines()
        val entry = Regex("""^([\w.]+):\s*"?([A-Za-z0-9_:]+)"?\s*(#.*)?$""")
        var checked = 0
        for (line in icons) {
            val match = entry.matchEntire(line) ?: continue
            val item = match.groupValues[2].lowercase()
            assertNotNull(BedrockTextures.lookup(item), "${match.groupValues[1]}: $item has no Bedrock texture")
            checked++
        }
        assertTrue(checked > 50, "only $checked icons found")
    }
}
