package dev.mizarc.waystonewarps.application.actions.whitelist

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.testWarp
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ToggleWhitelistTest {
    private val owner = UUID.randomUUID()
    private val friend = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val action = ToggleWhitelist(whitelists, repo, coOwners)
    private val warp = testWarp(owner).also { repo.add(it) }

    @Test
    fun togglingAddsThenRemoves() {
        assertEquals(true, action.execute(owner, warp.id, friend).getOrNull())
        assertTrue(whitelists.isWhitelisted(warp.id, friend))
        assertEquals(false, action.execute(owner, warp.id, friend).getOrNull())
        assertFalse(whitelists.isWhitelisted(warp.id, friend))
    }

    @Test
    fun strangersCannotEditButCoOwnersAndAdminsCan() {
        val stranger = UUID.randomUUID()
        assertFalse(action.execute(stranger, warp.id, friend).isSuccess)
        assertTrue(whitelists.entries.isEmpty())
        coOwners.grant(warp.id, stranger)
        assertTrue(action.execute(stranger, warp.id, friend).isSuccess)
        assertTrue(action.execute(UUID.randomUUID(), warp.id, UUID.randomUUID(), bypassOwnership = true).isSuccess)
    }

    @Test
    fun coOwnersAlreadyHaveAccessSoThereIsNothingToToggle() {
        coOwners.grant(warp.id, friend)
        assertFalse(action.execute(owner, warp.id, friend).isSuccess)
        assertTrue(whitelists.entries.isEmpty())
    }

    @Test
    fun unknownWarpFails() {
        assertFalse(action.execute(owner, UUID.randomUUID(), friend).isSuccess)
    }
}
