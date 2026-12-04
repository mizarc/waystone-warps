package dev.mizarc.waystonewarps.domain.coowner

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every access check goes through this wrapper, so a private waystone must stay usable by its co-owners only. */
class CoOwnerAwareWhitelistRepositoryTest {
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val repo = CoOwnerAwareWhitelistRepository(whitelists, coOwners)
    private val warp = UUID.randomUUID()
    private val listed = UUID.randomUUID()
    private val helper = UUID.randomUUID()
    private val stranger = UUID.randomUUID()

    @Test
    fun whitelistedPlayersAndCoOwnersHaveAccessAndStrangersDoNot() {
        whitelists.add(Whitelist(warp, listed))
        coOwners.grant(warp, helper)
        assertTrue(repo.isWhitelisted(warp, listed))
        assertTrue(repo.isWhitelisted(warp, helper))
        assertFalse(repo.isWhitelisted(warp, stranger))
        assertFalse(repo.isWhitelisted(UUID.randomUUID(), helper), "being a co-owner of one waystone grants nothing on another")
    }

    @Test
    fun listsAreTheUnionWithoutDuplicates() {
        whitelists.add(Whitelist(warp, listed))
        whitelists.add(Whitelist(warp, helper))
        coOwners.grant(warp, helper)
        assertEquals(setOf(listed, helper), repo.getByWarp(warp).toSet())
        assertEquals(2, repo.getByWarp(warp).size)

        val otherWarp = UUID.randomUUID()
        whitelists.add(Whitelist(otherWarp, helper))
        coOwners.grant(otherWarp, helper)
        coOwners.grant(UUID.randomUUID().also { whitelists.add(Whitelist(it, helper)) }, helper)
        assertEquals(3, repo.getByPlayer(helper).size)
    }

    @Test
    fun writesGoToTheRealWhitelistOnly() {
        coOwners.grant(warp, helper)
        repo.add(Whitelist(warp, listed))
        assertTrue(whitelists.isWhitelisted(warp, listed))
        repo.remove(warp, listed)
        assertFalse(whitelists.isWhitelisted(warp, listed))
        whitelists.add(Whitelist(warp, listed))
        repo.removeByWarp(warp)
        assertTrue(whitelists.entries.isEmpty())
        assertTrue(coOwners.isCoOwner(warp, helper), "clearing the whitelist must not demote co-owners")
    }
}
