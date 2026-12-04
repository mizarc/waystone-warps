package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.testWarp
import IconMeta
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateWarpIconTest {
    private val owner = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val effects = TestWorldEffects()
    private val coOwners = TestCoOwners()
    private val action = UpdateWarpIcon(repo, effects, coOwners)
    private val warp = testWarp(owner).also { repo.add(it) }

    @Test
    fun ownerSetsTheIconAndItsMetadata() {
        val meta = IconMeta(potionTypeKey = "swiftness")
        assertTrue(action.execute(owner, warp.id, "POTION", meta).isSuccess)
        assertEquals("POTION", warp.icon)
        assertEquals("swiftness", warp.iconMeta.potionTypeKey)
        assertEquals("LODESTONE", effects.lastModified!!.first.icon)
    }

    @Test
    fun changingTheIconWithoutMetaClearsOldMeta() {
        action.execute(owner, warp.id, "POTION", IconMeta(potionTypeKey = "swiftness"))
        action.execute(owner, warp.id, "DIAMOND")
        assertEquals(IconMeta(), warp.iconMeta, "a diamond must not keep the old potion's data")
    }

    @Test
    fun strangersAreRefusedCoOwnersAndAdminsAreNot() {
        val other = UUID.randomUUID()
        assertFalse(action.execute(other, warp.id, "DIAMOND").isSuccess)
        assertEquals("LODESTONE", warp.icon)
        coOwners.grant(warp.id, other)
        assertTrue(action.execute(other, warp.id, "DIAMOND").isSuccess)
        assertTrue(action.execute(UUID.randomUUID(), warp.id, "EMERALD", bypassOwnership = true).isSuccess)
        assertFalse(action.execute(owner, UUID.randomUUID(), "DIAMOND").isSuccess)
    }
}
