package dev.mizarc.waystonewarps.domain.warps

import IconMeta
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.lang.reflect.Modifier
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

/**
 * Warp.copy() and IconMeta are written out field by field, so a field added later is easy to forget in copy(). The
 * "old" half of every modified event comes from copy(), so a forgotten field would silently read as the default there.
 */
class WarpCopyTest {
    private fun fieldNames(type: Class<*>): Set<String> = type.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) && !it.isSynthetic && '$' !in it.name }
        .map { it.name }.toSet()

    private val everyIconMetaField = setOf(
        "schemaVersion", "strings", "floats", "flags", "colorsArgb", "potionTypeKey", "leatherColorRgb",
        "trimPatternKey", "trimMaterialKey", "bannerBaseColor", "bannerPatterns", "skullTextureValue",
        "skullTextureSignature", "fireworkStarColorRgb"
    )
    private val everyWarpField = setOf(
        "id", "playerId", "creationTime", "name", "worldId", "position", "icon", "iconMeta", "block", "accessLevel",
        "groupId", "paidCost", "skinPaidCost", "breakCount", "defaultBreakCount", "breakPeriod"
    )

    private fun fullIconMeta() = IconMeta(
        schemaVersion = 2, strings = listOf("s"), floats = listOf(1.5f), flags = listOf(true), colorsArgb = listOf(7),
        potionTypeKey = "swiftness", leatherColorRgb = 11, trimPatternKey = "coast", trimMaterialKey = "gold",
        bannerBaseColor = "RED", bannerPatterns = listOf("stripe_top"), skullTextureValue = "tex",
        skullTextureSignature = "sig", fireworkStarColorRgb = 13
    )

    @Test
    fun iconMetaHasExactlyTheFieldsTheseTestsKnowAbout() {
        assertEquals(everyIconMetaField, fieldNames(IconMeta::class.java),
            "IconMeta changed: add the new field to Warp.copy() and to fullIconMeta() and everyIconMetaField here")
    }

    @Test
    fun warpHasExactlyTheFieldsTheseTestsKnowAbout() {
        assertEquals(everyWarpField, fieldNames(Warp::class.java),
            "Warp changed: add the new field to Warp.copy() and to everyWarpField here")
    }

    @Test
    fun aCopyHasTheSameValueInEveryDataField() {
        val original = Warp(
            UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-02-03T04:05:06Z"), "Name", UUID.randomUUID(),
            Position3D(1, 2, 3), "POTION", fullIconMeta(), "STONE", WarpAccess.PRIVATE, UUID.randomUUID(), "paid", "skinPaid"
        ).also { it.breakCount = 1 }

        val copy = original.copy()

        assertNotSame(original, copy)
        // Not compared: defaultBreakCount (a constant) and breakPeriod (the live state of a reset timer).
        for (name in everyWarpField - setOf("defaultBreakCount", "breakPeriod")) {
            val field = Warp::class.java.getDeclaredField(name).also { it.isAccessible = true }
            assertEquals(field.get(original), field.get(copy), "Warp.copy() lost '$name'")
        }
    }

    @Test
    fun changingTheCopyLeavesTheOriginalAlone() {
        val original = Warp(UUID.randomUUID(), UUID.randomUUID(), Position3D(0, 0, 0), "Before", "STONE")
        val copy = original.copy()
        copy.name = "After"
        copy.position = Position3D(9, 9, 9)
        copy.accessLevel = WarpAccess.GLOBAL
        assertEquals("Before", original.name)
        assertEquals(Position3D(0, 0, 0), original.position)
        assertEquals(WarpAccess.PUBLIC, original.accessLevel)
    }
}
