package dev.mizarc.waystonewarps.application.actions.teleport

import dev.mizarc.waystonewarps.application.results.TeleportResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** The single list of rules behind both the instant and the timed teleport. */
class TeleportChecksTest {
    private val now = 1_000_000L

    private fun input(
        permission: Boolean = true, cooldown: Long = 0, last: Long = 0, sameWorld: Boolean = true,
        sameGroup: Boolean = false, groupPermission: Boolean = false, worldPermission: Boolean = false,
        affordable: Boolean = true, isPrivate: Boolean = false, owner: Boolean = false, whitelisted: Boolean = false,
        bypass: Boolean = false, worldDisabled: Boolean = false, regionAllows: Boolean = true
    ) = TeleportChecks.Input(permission, cooldown, last, now, sameWorld, sameGroup, groupPermission, worldPermission,
        affordable, isPrivate, owner, whitelisted, bypass, worldDisabled, regionAllows)

    @Test
    fun aDisabledWorldRefusesTheTeleportEvenForTheOwnerButPermissionComesFirst() {
        assertEquals(TeleportResult.WORLD_NOT_FOUND, TeleportChecks.check(input(worldDisabled = true, owner = true)))
        assertEquals(TeleportResult.PERMISSION_DENIED, TeleportChecks.check(input(permission = false, worldDisabled = true)))
    }

    @Test
    fun anOrdinaryTeleportPasses() {
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input()))
    }

    @Test
    fun withoutTheBasePermissionNothingElseMatters() {
        assertEquals(TeleportResult.PERMISSION_DENIED, TeleportChecks.check(input(permission = false, cooldown = 30, last = now)))
    }

    @Test
    fun aRunningCooldownBlocksAndAnExpiredOneDoesNot() {
        assertEquals(TeleportResult.ON_COOLDOWN, TeleportChecks.check(input(cooldown = 30, last = now - 10_000)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(cooldown = 30, last = now - 30_000)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(cooldown = 0, last = now)), "no cooldown configured")
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(cooldown = 30, last = 0)), "never teleported")
    }

    @Test
    fun secondsRemainingRoundsUp() {
        assertEquals(21, TeleportChecks.cooldownRemainingSeconds(30, now - 10_000, now))
        assertEquals(1, TeleportChecks.cooldownRemainingSeconds(30, now - 29_500, now))
        assertEquals(0, TeleportChecks.cooldownRemainingSeconds(30, now - 30_000, now))
        assertEquals(0, TeleportChecks.cooldownRemainingSeconds(0, now, now))
    }

    @Test
    fun anotherWorldNeedsTheWorldPermissionOrTheGroupPermissionInTheSameGroup() {
        assertEquals(TeleportResult.INTERWORLD_PERMISSION_DENIED, TeleportChecks.check(input(sameWorld = false)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(sameWorld = false, worldPermission = true)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(sameWorld = false, sameGroup = true, groupPermission = true)))
        assertEquals(TeleportResult.INTERWORLD_PERMISSION_DENIED,
            TeleportChecks.check(input(sameWorld = false, sameGroup = false, groupPermission = true)),
            "the group permission only helps inside a shared group")
        assertEquals(TeleportResult.INTERWORLD_PERMISSION_DENIED,
            TeleportChecks.check(input(sameWorld = false, sameGroup = true)), "being in the group is not enough")
    }

    @Test
    fun fundsAreCheckedBeforeTheLock() {
        assertEquals(TeleportResult.INSUFFICIENT_FUNDS, TeleportChecks.check(input(affordable = false, isPrivate = true)))
    }

    @Test
    fun privateWaystonesNeedOwnershipAWhitelistEntryOrTheBypass() {
        assertEquals(TeleportResult.LOCKED, TeleportChecks.check(input(isPrivate = true)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(isPrivate = true, owner = true)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(isPrivate = true, whitelisted = true)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(isPrivate = true, bypass = true)))
    }

    @Test
    fun aRegionThatForbidsUseRefusesEvenTheOwner() {
        assertEquals(TeleportResult.REGION_DENIED, TeleportChecks.check(input(regionAllows = false)))
        assertEquals(TeleportResult.REGION_DENIED, TeleportChecks.check(input(regionAllows = false, owner = true)))
        assertEquals(TeleportResult.SUCCESS, TeleportChecks.check(input(regionAllows = true)))
    }

    @Test
    fun theRegionRuleComesAfterPermissionAndTheDisabledWorldButBeforeTheCooldownAndCost() {
        assertEquals(TeleportResult.PERMISSION_DENIED, TeleportChecks.check(input(permission = false, regionAllows = false)))
        assertEquals(TeleportResult.WORLD_NOT_FOUND, TeleportChecks.check(input(worldDisabled = true, regionAllows = false)))
        assertEquals(TeleportResult.REGION_DENIED,
            TeleportChecks.check(input(regionAllows = false, cooldown = 30, last = now, affordable = false)))
    }
}
