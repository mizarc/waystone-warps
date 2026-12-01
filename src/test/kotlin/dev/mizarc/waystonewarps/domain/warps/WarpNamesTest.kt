package dev.mizarc.waystonewarps.domain.warps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WarpNamesTest {
    @Test
    fun legacyColoursAreConverted() {
        assertEquals("§6Spawn", WarpNames.fromTyped("&6Spawn"))
        assertEquals("§aGreen §cRed", WarpNames.fromTyped("&aGreen &cRed"))
    }

    @Test
    fun codesAreCaseInsensitive() {
        assertEquals("§cHome", WarpNames.fromTyped("&CHome"))
        assertEquals("§lBold", WarpNames.fromTyped("&LBold"))
    }

    @Test
    fun hexColoursAreConverted() {
        assertEquals("§x§f§f§8§8§0§0Spawn", WarpNames.fromTyped("&#FF8800Spawn"))
    }

    @Test
    fun incompleteHexIsLeftAlone() {
        assertEquals("&#FF88Spawn", WarpNames.fromTyped("&#FF88Spawn"))
    }

    @Test
    fun obfuscatedCodesAreDropped() {
        assertEquals("Hidden", WarpNames.fromTyped("&kHidden"))
        assertEquals("Hidden", WarpNames.fromTyped("§kHidden"))
    }

    @Test
    fun doubledAmpersandIsLiteral() {
        assertEquals("R&D Lab", WarpNames.fromTyped("R&&D Lab"))
    }

    @Test
    fun ordinaryAmpersandsAndUnknownCodesStay() {
        assertEquals("Fish & Chips", WarpNames.fromTyped("Fish & Chips"))
        assertEquals("&zOdd", WarpNames.fromTyped("&zOdd"))
        assertEquals("Trailing&", WarpNames.fromTyped("Trailing&"))
    }

    @Test
    fun existingSectionCodesAreKept() {
        assertEquals("§6Spawn", WarpNames.fromTyped("§6Spawn"))
    }

    @Test
    fun plainRemovesAllCodes() {
        assertEquals("Spawn", WarpNames.plain("§6Spawn"))
        assertEquals("Spawn", WarpNames.plain("§x§f§f§8§8§0§0§lSpawn"))
        assertEquals("", WarpNames.plain("§6§l"))
    }

    @Test
    fun typedFormRoundTrips() {
        for (typed in listOf("&6Spawn", "&#FF8800&lNether Hub", "R&&D Lab", "Fish & Chips", "&aA &cB")) {
            assertEquals(WarpNames.fromTyped(typed), WarpNames.fromTyped(WarpNames.toTyped(WarpNames.fromTyped(typed))))
        }
        assertEquals("&6Spawn", WarpNames.toTyped("§6Spawn"))
        assertEquals("&#ff8800Spawn", WarpNames.toTyped("§x§f§f§8§8§0§0Spawn"))
        assertEquals("R&&D", WarpNames.toTyped("R&D"))
    }

    @Test
    fun bedrockGetsNearestLegacyColourAndLosesJavaOnlyFormats() {
        assertEquals("§6Spawn", WarpNames.forBedrock("§x§f§f§a§a§0§0Spawn"))
        assertEquals("Struck", WarpNames.forBedrock("§mStruck"))
        assertEquals("Under", WarpNames.forBedrock("§nUnder"))
        assertEquals("§l§6Bold", WarpNames.forBedrock("§l§6Bold"))
        assertTrue(WarpNames.forBedrock("§x§0§0§0§0§0§0Dark").startsWith("§0"))
    }
}
