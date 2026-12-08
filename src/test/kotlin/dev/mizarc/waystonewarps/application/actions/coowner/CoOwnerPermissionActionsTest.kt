package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestWarpGroups
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroup
import dev.mizarc.waystonewarps.application.actions.management.AssignWarpGroupResult
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpIcon
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpName
import dev.mizarc.waystonewarps.application.actions.whitelist.ToggleWhitelist
import dev.mizarc.waystonewarps.application.actions.world.MoveWarp
import dev.mizarc.waystonewarps.application.results.CoOwnerResult
import dev.mizarc.waystonewarps.application.results.MoveWarpResult
import dev.mizarc.waystonewarps.application.results.UpdateWarpNameResult
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the owner chooses per co-owner: setting it, reading it, and every action honouring it. */
class CoOwnerPermissionActionsTest {
    private val owner = UUID.randomUUID()
    private val helper = UUID.randomUUID()
    private val target = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val coOwners = TestCoOwners()
    private val effects = TestWorldEffects()
    private val warp = testWarpAt(owner, Position3D(0, 64, 0), world).also { repo.add(it) }
    private val set = SetCoOwnerPermission(coOwners, repo)
    private val get = GetCoOwnerPermissions(coOwners)

    private fun helperWith(vararg allowed: CoOwnerPermission) {
        coOwners.grant(warp.id, helper)
        coOwners.setPermissions(warp.id, helper, CoOwnerPermissions.of(*allowed))
    }

    // ---- setting and reading

    @Test
    fun aNewCoOwnerHasEverythingAndANonCoOwnerHasNothing() {
        coOwners.grant(warp.id, helper)
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, helper))
        assertEquals(CoOwnerPermissions.NONE, get.execute(warp.id, target))
    }

    @Test
    fun theOwnerReplacesWhatACoOwnerMayDo() {
        coOwners.grant(warp.id, helper)
        val only = CoOwnerPermissions.of(CoOwnerPermission.RENAME, CoOwnerPermission.ICON)
        assertEquals(CoOwnerResult.SUCCESS, set.execute(owner, warp.id, helper, only))
        assertEquals(only, get.execute(warp.id, helper))
    }

    @Test
    fun toggleFlipsOnePermissionAndKeepsTheRest() {
        coOwners.grant(warp.id, helper)
        assertEquals(CoOwnerResult.SUCCESS, set.toggle(owner, warp.id, helper, CoOwnerPermission.MOVE))
        assertFalse(get.execute(warp.id, helper).has(CoOwnerPermission.MOVE))
        assertEquals(CoOwnerPermissions.ALL.without(CoOwnerPermission.MOVE), get.execute(warp.id, helper))
        assertEquals(CoOwnerResult.SUCCESS, set.toggle(owner, warp.id, helper, CoOwnerPermission.MOVE))
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, helper))
    }

    @Test
    fun onlyTheOwnerOrAnAdminCanChangePermissions() {
        coOwners.grant(warp.id, helper)
        assertEquals(CoOwnerResult.NOT_AUTHORIZED, set.execute(helper, warp.id, helper, CoOwnerPermissions.ALL), "a co-owner cannot give themselves more")
        assertEquals(CoOwnerResult.NOT_AUTHORIZED, set.toggle(UUID.randomUUID(), warp.id, helper, CoOwnerPermission.SKIN))
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, helper))
        assertEquals(CoOwnerResult.SUCCESS, set.toggle(UUID.randomUUID(), warp.id, helper, CoOwnerPermission.SKIN, bypassOwnership = true))
        assertFalse(get.execute(warp.id, helper).has(CoOwnerPermission.SKIN))
    }

    @Test
    fun edgeCases() {
        assertEquals(CoOwnerResult.WARP_NOT_FOUND, set.execute(owner, UUID.randomUUID(), helper, CoOwnerPermissions.NONE))
        assertEquals(CoOwnerResult.WARP_NOT_FOUND, set.toggle(owner, UUID.randomUUID(), helper, CoOwnerPermission.MOVE))
        assertEquals(CoOwnerResult.NOT_CO_OWNER, set.execute(owner, warp.id, target, CoOwnerPermissions.NONE))
        assertEquals(CoOwnerResult.NOT_CO_OWNER, set.toggle(owner, warp.id, target, CoOwnerPermission.MOVE))
        assertEquals(CoOwnerPermissions.NONE, get.execute(warp.id, target), "nothing was created for a player who is not a co-owner")
    }

    @Test
    fun aRevokedCoOwnerWhoIsAppointedAgainStartsWithEverything() {
        coOwners.grant(warp.id, helper)
        set.execute(owner, warp.id, helper, CoOwnerPermissions.NONE)
        coOwners.revoke(warp.id, helper)
        coOwners.grant(warp.id, helper)
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, helper))
    }

    // ---- each action honours its permission

    @Test
    fun accessNeedsTheAccessPermission() {
        val action = ToggleLock(repo, effects, coOwners)
        helperWith(CoOwnerPermission.RENAME)
        assertFalse(action.execute(helper, warp.id).isSuccess)
        helperWith(CoOwnerPermission.ACCESS)
        assertTrue(action.execute(helper, warp.id).isSuccess)
        assertTrue(action.execute(owner, warp.id).isSuccess, "the owner is unaffected")
        assertTrue(action.execute(UUID.randomUUID(), warp.id, bypassOwnership = true).isSuccess, "so is an admin")
    }

    @Test
    fun theWhitelistNeedsThePlayersPermission() {
        val action = ToggleWhitelist(TestWhitelists(), repo, coOwners)
        helperWith(CoOwnerPermission.ACCESS)
        assertFalse(action.execute(helper, warp.id, target).isSuccess)
        helperWith(CoOwnerPermission.PLAYERS)
        assertTrue(action.execute(helper, warp.id, target).isSuccess)
        assertTrue(action.execute(owner, warp.id, UUID.randomUUID()).isSuccess)
        assertTrue(action.execute(UUID.randomUUID(), warp.id, UUID.randomUUID(), bypassOwnership = true).isSuccess)
    }

    @Test
    fun theWhitelistStillRefusesAnotherCoOwnerAsTheTarget() {
        val action = ToggleWhitelist(TestWhitelists(), repo, coOwners)
        helperWith(CoOwnerPermission.PLAYERS)
        coOwners.grant(warp.id, target)
        assertFalse(action.execute(helper, warp.id, target).isSuccess, "co-owners always have access")
    }

    @Test
    fun renamingNeedsTheRenamePermission() {
        val action = UpdateWarpName(repo, effects, effects, coOwners)
        helperWith(CoOwnerPermission.ICON)
        assertEquals(UpdateWarpNameResult.NOT_AUTHORIZED, action.execute(warp.id, helper, "Nope"))
        helperWith(CoOwnerPermission.RENAME)
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, helper, "Yes"))
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, owner, "Owner"))
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, UUID.randomUUID(), "Admin", bypassOwnership = true))
    }

    @Test
    fun theIconNeedsTheIconPermission() {
        val action = UpdateWarpIcon(repo, effects, coOwners)
        helperWith(CoOwnerPermission.RENAME)
        assertFalse(action.execute(helper, warp.id, "DIAMOND").isSuccess)
        assertEquals("LODESTONE", warp.icon)
        helperWith(CoOwnerPermission.ICON)
        assertTrue(action.execute(helper, warp.id, "DIAMOND").isSuccess)
        assertTrue(action.execute(owner, warp.id, "EMERALD").isSuccess)
        assertTrue(action.execute(UUID.randomUUID(), warp.id, "GOLD_INGOT", bypassOwnership = true).isSuccess)
    }

    @Test
    fun aGroupNeedsTheGroupPermission() {
        val groups = TestWarpGroups()
        val group = WarpGroup(UUID.randomUUID(), owner, "G").also { groups.add(it) }
        val action = AssignWarpGroup(repo, groups, coOwners)
        helperWith(CoOwnerPermission.MOVE)
        assertEquals(AssignWarpGroupResult.NOT_AUTHORIZED, action.execute(helper, warp.id, group.id))
        helperWith(CoOwnerPermission.GROUP)
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(helper, warp.id, group.id))
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(owner, warp.id, group.id))
        assertEquals(AssignWarpGroupResult.SUCCESS, action.execute(UUID.randomUUID(), warp.id, group.id, bypassOwnership = true))
    }

    @Test
    fun movingNeedsTheMovePermission() {
        val action = MoveWarp(repo, effects, effects, effects, effects, TestConfig().also { it.moveRadius = 10.0 }, coOwners)
        helperWith(CoOwnerPermission.GROUP)
        assertEquals(MoveWarpResult.NOT_OWNER, action.execute(helper, warp.id, world, Position3D(1, 64, 0), false, false))
        assertEquals(Position3D(0, 64, 0), warp.position)
        helperWith(CoOwnerPermission.MOVE)
        assertEquals(MoveWarpResult.SUCCESS, action.execute(helper, warp.id, world, Position3D(2, 64, 0), false, false))
        assertEquals(MoveWarpResult.SUCCESS, action.execute(owner, warp.id, world, Position3D(3, 64, 0), false, false))
        assertEquals(MoveWarpResult.SUCCESS, action.execute(UUID.randomUUID(), warp.id, world, Position3D(4, 64, 0), false, false, true))
    }

    @Test
    fun aCoOwnerWithNothingCanDoNothingEvenThoughTheyStillCount() {
        coOwners.grant(warp.id, helper)
        set.execute(owner, warp.id, helper, CoOwnerPermissions.NONE)
        assertTrue(coOwners.isCoOwner(warp.id, helper))
        assertFalse(ToggleLock(repo, effects, coOwners).execute(helper, warp.id).isSuccess)
        assertFalse(UpdateWarpIcon(repo, effects, coOwners).execute(helper, warp.id, "DIAMOND").isSuccess)
        assertFalse(ToggleWhitelist(TestWhitelists(), repo, coOwners).execute(helper, warp.id, target).isSuccess)
    }

    // ---- what a new co-owner starts with (coowner_default_permissions)

    private fun appoint(start: CoOwnerPermissions?): CoOwnerResult {
        val discoveries = dev.mizarc.waystonewarps.application.TestDiscoveries()
        discoveries.add(dev.mizarc.waystonewarps.domain.discoveries.Discovery(warp.id, helper, java.time.Instant.now()))
        val add = if (start == null) AddCoOwner(coOwners, repo, discoveries)
        else AddCoOwner(coOwners, repo, discoveries, defaultPermissions = { start })
        return add.execute(owner, warp.id, helper)
    }

    @Test
    fun withoutTheOptionANewCoOwnerHasEverything() {
        assertEquals(CoOwnerResult.SUCCESS, appoint(null))
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, helper))
    }

    @Test
    fun aNewCoOwnerStartsWithTheConfiguredPermissions() {
        val start = CoOwnerPermissions.of(CoOwnerPermission.RENAME, CoOwnerPermission.ICON)
        assertEquals(CoOwnerResult.SUCCESS, appoint(start))
        assertEquals(start, get.execute(warp.id, helper))
        assertTrue(coOwners.hasPermission(warp.id, helper, CoOwnerPermission.RENAME))
        assertFalse(coOwners.hasPermission(warp.id, helper, CoOwnerPermission.MOVE))
    }

    @Test
    fun anEmptyConfiguredListStartsWithNothing() {
        assertEquals(CoOwnerResult.SUCCESS, appoint(CoOwnerPermissions.NONE))
        assertEquals(CoOwnerPermissions.NONE, get.execute(warp.id, helper))
        assertTrue(coOwners.isCoOwner(warp.id, helper))
    }

    @Test
    fun reappointingGivesTheCurrentDefaultsNotTheOldOnes() {
        assertEquals(CoOwnerResult.SUCCESS, appoint(CoOwnerPermissions.of(CoOwnerPermission.ICON)))
        coOwners.revoke(warp.id, helper)
        assertEquals(CoOwnerResult.SUCCESS, appoint(CoOwnerPermissions.of(CoOwnerPermission.GROUP)))
        assertEquals(CoOwnerPermissions.of(CoOwnerPermission.GROUP), get.execute(warp.id, helper))
    }

    @Test
    fun changingTheDefaultsLeavesExistingCoOwnersAlone() {
        val existing = UUID.randomUUID()
        coOwners.grant(warp.id, existing)
        appoint(CoOwnerPermissions.NONE)
        assertEquals(CoOwnerPermissions.ALL, get.execute(warp.id, existing))
    }
}
