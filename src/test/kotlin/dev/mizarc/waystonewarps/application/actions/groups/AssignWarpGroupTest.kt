package dev.mizarc.waystonewarps.application.actions.groups

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpGroups
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroup
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroupResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssignWarpGroupTest {
    private val owner = UUID.randomUUID()
    private val stranger = UUID.randomUUID()
    private val groups = TestWarpGroups()
    private val warps = TestWarpRepository()
    private val coOwners = TestCoOwners()
    private val action = AssignWarpGroup(warps, groups, coOwners)
    private val warp = testWarp(owner).also { warps.add(it) }
    private val group = WarpGroup(UUID.randomUUID(), owner, "G").also { groups.add(it) }

    @Test
    fun theOwnerCanPutAWarpInAGroup() {
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(owner, warp.id, group.id))
        assertEquals(group.id, warps.getById(warp.id)!!.groupId)
    }

    @Test
    fun aCoOwnerCanToo() {
        coOwners.grant(warp.id, stranger)
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(stranger, warp.id, group.id))
    }

    @Test
    fun theBypassPermissionLetsAnAdminDoIt() {
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(stranger, warp.id, group.id, bypassOwnership = true))
    }

    @Test
    fun aStrangerIsRefusedAndNothingChanges() {
        assertEquals(AssignWarpGroupResult.NOT_AUTHORIZED, action.execute(stranger, warp.id, group.id))
        assertNull(warps.getById(warp.id)!!.groupId)
    }

    @Test
    fun aCoOwnerOfAnotherWarpIsStillAStranger() {
        val other = testWarp(owner).also { warps.add(it) }
        coOwners.grant(other.id, stranger)
        assertEquals(AssignWarpGroupResult.NOT_AUTHORIZED, action.execute(stranger, warp.id, group.id))
    }

    @Test
    fun anUnknownWarpOrGroupIsReported() {
        assertEquals(AssignWarpGroupResult.WARP_NOT_FOUND, action.execute(owner, UUID.randomUUID(), group.id))
        assertEquals(AssignWarpGroupResult.GROUP_NOT_FOUND, action.execute(owner, warp.id, UUID.randomUUID()))
        assertNull(warps.getById(warp.id)!!.groupId)
    }

    @Test
    fun anUnknownGroupDoesNotWipeTheCurrentOne() {
        action.execute(owner, warp.id, group.id)
        action.execute(owner, warp.id, UUID.randomUUID())
        assertEquals(group.id, warps.getById(warp.id)!!.groupId)
    }

    @Test
    fun aNullGroupTakesTheWarpOutOfItsGroup() {
        action.execute(owner, warp.id, group.id)
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(owner, warp.id, null))
        assertNull(warps.getById(warp.id)!!.groupId)
    }
}
