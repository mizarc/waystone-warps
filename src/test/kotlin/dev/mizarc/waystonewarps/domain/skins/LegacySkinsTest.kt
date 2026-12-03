package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegacySkinsTest {
    private val defaults = mapOf("A" to listOf("STONE", "LODESTONE", "STONE", "STONE", "STONE_SLAB"))

    @Test
    fun identicalIsUntouchedIgnoringCase() {
        assertTrue(LegacySkins.matchesDefaults(mapOf("A" to listOf("stone", "lodestone", "STONE", " STONE", "STONE_SLAB")), defaults))
    }

    @Test
    fun anyDifferenceCountsAsCustomised() {
        assertFalse(LegacySkins.matchesDefaults(mapOf("A" to listOf("STONE", "LODESTONE", "STONE", "STONE", "OAK_SLAB")), defaults))
        assertFalse(LegacySkins.matchesDefaults(defaults + ("B" to listOf("X")), defaults))
        assertFalse(LegacySkins.matchesDefaults(emptyMap(), defaults))
    }
}
