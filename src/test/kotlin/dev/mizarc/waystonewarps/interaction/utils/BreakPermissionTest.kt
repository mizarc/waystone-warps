package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.testWarp
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Intended behaviour from the owner: a co-owner must NOT be able to delete a waystone. WaystoneDestructionListener uses this check. */
class BreakPermissionTest {
    private val owner = UUID.randomUUID()
    private val stranger = UUID.randomUUID()

    @Test
    fun theOwnerCanBreakTheirWaystone() {
        assertTrue(BreakPermission.mayBreak(owner, owner, hasBypass = false))
    }

    @Test
    fun aStrangerCannotBreakIt() {
        assertFalse(BreakPermission.mayBreak(stranger, owner, hasBypass = false))
    }

    @Test
    fun aCoOwnerCannotBreakIt() {
        val warp = testWarp(owner, "Home")
        val coOwners = TestCoOwners().also { it.grant(warp.id, stranger) }
        assertTrue(coOwners.isCoOwner(warp.id, stranger), "setup: the player really is a co-owner")

        assertFalse(BreakPermission.mayBreak(stranger, warp.playerId, hasBypass = false))
    }

    @Test
    fun theBypassPermissionLetsAnyoneBreakIt() {
        assertTrue(BreakPermission.mayBreak(stranger, owner, hasBypass = true))
    }
}
