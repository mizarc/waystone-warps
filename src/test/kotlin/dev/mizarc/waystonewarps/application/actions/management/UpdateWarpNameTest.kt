package dev.mizarc.waystonewarps.application.actions.management

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.UpdateWarpNameResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UpdateWarpNameTest {
    private val owner = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val effects = TestWorldEffects()
    private val coOwners = TestCoOwners()
    private val action = UpdateWarpName(repo, effects, effects, coOwners)
    private val warp = testWarp(owner, "Old").also { repo.add(it) }

    @Test
    fun ownerCanRenameAndTypedColourCodesAreStoredAsRealCodes() {
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, owner, "&6Home"))
        assertEquals(WarpNames.fromTyped("&6Home"), repo.getById(warp.id)!!.name)
        assertEquals(listOf("updateHologram", "warpModified"), effects.calls)
        assertEquals("Old", effects.lastModified!!.first.name, "listeners get the old name to compare against")
    }

    @Test
    fun blankNamesAreRefusedEvenWhenTheyAreOnlyColourCodes() {
        for (name in listOf("", "   ", "&7", "&7&l ")) {
            assertEquals(UpdateWarpNameResult.NAME_BLANK, action.execute(warp.id, owner, name), "'$name'")
        }
        assertEquals("Old", warp.name)
    }

    @Test
    fun unknownWarp() {
        assertEquals(UpdateWarpNameResult.WARP_NOT_FOUND, action.execute(UUID.randomUUID(), owner, "New"))
    }

    @Test
    fun strangersCannotRenameButCoOwnersAndAdminsCan() {
        val stranger = UUID.randomUUID()
        assertEquals(UpdateWarpNameResult.NOT_AUTHORIZED, action.execute(warp.id, stranger, "Nope"))
        assertEquals("Old", warp.name)
        coOwners.grant(warp.id, stranger)
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, stranger, "ByCoOwner"))
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, UUID.randomUUID(), "ByAdmin", bypassOwnership = true))
        assertEquals("ByAdmin", warp.name)
    }

    @Test
    fun duplicateNamesAreCheckedAgainstTheOwnersWaystonesNotTheEditors() {
        repo.add(testWarp(owner, "Taken"))
        val helper = UUID.randomUUID()
        coOwners.grant(warp.id, helper)
        repo.add(testWarp(helper, "HelpersOwn")) // the helper's own waystone must not block a rename of the owner's
        assertEquals(UpdateWarpNameResult.NAME_ALREADY_TAKEN, action.execute(warp.id, helper, "Taken"))
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, helper, "HelpersOwn"))
        assertTrue(effects.calls.isNotEmpty())
    }
}
