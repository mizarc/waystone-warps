package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The per-skin sounds and particles read from a pack file. */
class SkinEffectsTest {
    private val blocks = setOf("STONE", "LODESTONE", "STONE_SLAB")
    private val particles = setOf("END_ROD", "ENCHANT")
    private val parser = SkinPackParser({ it in blocks }, { it in blocks }, { it in particles })
    private val five = listOf("stone", "lodestone", "stone", "stone", "stone_slab")

    private fun skin(extra: Map<String, Any?>, warns: MutableList<String> = mutableListOf()): Skin {
        val entry = mapOf<String, Any?>("blocks" to five) + extra
        return parser.parse("p", mapOf("skins" to mapOf("A" to entry))) { warns += it }!!.skins.single()
    }

    @Test
    fun aSkinWithoutEffectsPlaysNothingExtra() {
        assertTrue(skin(emptyMap()).effects.isNone)
    }

    @Test
    fun allFourEffectFieldsAreRead() {
        val effects = skin(mapOf(
            "departure_sound" to "Entity.Enderman.Teleport", "departure_particle" to "end rod",
            "arrival_sound" to "minecraft:block.amethyst_block.chime", "arrival_particle" to "minecraft:enchant"
        )).effects
        assertEquals(SkinEffect("entity.enderman.teleport", "END_ROD"), effects.departure)
        assertEquals(SkinEffect("minecraft:block.amethyst_block.chime", "ENCHANT"), effects.arrival)
    }

    @Test
    fun aBadValueIsWarnedAboutAndLeftOutButTheRestStays() {
        val warns = mutableListOf<String>()
        val effects = skin(mapOf(
            "arrival_sound" to "BLOCK_AMETHYST_BLOCK_CHIME", "arrival_particle" to "NOT_A_PARTICLE",
            "departure_sound" to "entity.player.levelup"
        ), warns).effects
        assertEquals(SkinEffect.NONE, effects.arrival)
        assertEquals("entity.player.levelup", effects.departure.sound)
        assertEquals(2, warns.size)
        assertTrue(warns.any { it.contains("arrival_sound") })
        assertTrue(warns.any { it.contains("arrival_particle") })
    }

    @Test
    fun aBadEffectNeverDropsTheSkin() {
        assertEquals("A", skin(mapOf("arrival_sound" to "???", "departure_particle" to 5)).key)
    }

    @Test
    fun soundKeysNeedADotUnlessTheyBelongToAResourcePack() {
        assertEquals("entity.player.levelup", SkinEffects.normalizeSound(" Entity.Player.Levelup "))
        assertEquals("mypack:teleport", SkinEffects.normalizeSound("mypack:teleport"))
        assertNull(SkinEffects.normalizeSound("minecraft:teleport"))
        assertNull(SkinEffects.normalizeSound("ENTITY_PLAYER_LEVELUP"))
        assertNull(SkinEffects.normalizeSound("has space.here"))
        assertNull(SkinEffects.normalizeSound("   "))
        assertNull(SkinEffects.normalizeSound(null))
    }

    @Test
    fun particleNamesAreTidied() {
        assertEquals("END_ROD", SkinEffects.normalizeParticle("minecraft:End Rod"))
        assertNull(SkinEffects.normalizeParticle(""))
        assertNull(SkinEffects.normalizeParticle(null))
    }
}
