package dev.mizarc.waystonewarps.application.actions

import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.coowner.AddCoOwner
import dev.mizarc.waystonewarps.application.actions.coowner.RemoveCoOwner
import dev.mizarc.waystonewarps.application.actions.management.ToggleLock
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpName
import dev.mizarc.waystonewarps.application.actions.world.BreakWarpBlock
import dev.mizarc.waystonewarps.application.results.UpdateWarpNameResult
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The actions that change a waystone write one audit entry each, with who did it, and only when they succeed. */
class AuditedActionsTest {
    private val owner = UUID.randomUUID()
    private val admin = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val spot = Position3D(5, 64, 5)
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()
    private val audit = TestAuditLog()
    private val warp = testWarpAt(owner, spot, world, "Old").also { repo.add(it) }

    @Test
    fun renamingLogsWhoAndTheOldAndNewName() {
        val action = UpdateWarpName(repo, effects, effects, coOwners, audit)
        assertEquals(UpdateWarpNameResult.SUCCESS, action.execute(warp.id, owner, "New"))
        val entry = audit.records.single()
        assertEquals(AuditAction.RENAME, entry.action)
        assertEquals(owner, entry.actor)
        assertEquals("Old -> New", entry.details)
    }

    @Test
    fun aRefusedRenameLogsNothing() {
        val action = UpdateWarpName(repo, effects, effects, coOwners, audit)
        assertEquals(UpdateWarpNameResult.NOT_AUTHORIZED, action.execute(warp.id, UUID.randomUUID(), "New"))
        assertTrue(audit.records.isEmpty())
    }

    @Test
    fun lockingLogsTheAccessChange() {
        ToggleLock(repo, effects, coOwners, null, audit).execute(owner, warp.id)
        val entry = audit.records.single()
        assertEquals(AuditAction.ACCESS, entry.action)
        assertEquals("PUBLIC -> PRIVATE", entry.details)
    }

    @Test
    fun breakingLogsOnlyTheHitThatBreaksIt() {
        val action = BreakWarpBlock(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, audit = audit)
        action.execute(spot, world, owner)
        action.execute(spot, world, owner)
        assertTrue(audit.records.isEmpty(), "two hits only damage it")
        action.execute(spot, world, owner)
        val entry = audit.records.single()
        assertEquals(AuditAction.BREAK, entry.action)
        assertEquals(owner, entry.actor)
    }

    @Test
    fun anAdminDeleteLogsTheAdmin() {
        DeleteWarp(repo, effects, discoveries, whitelists, effects, effects, effects, coOwners, notifications, audit)
            .execute(warp.id, admin)
        val entry = audit.records.single()
        assertEquals(AuditAction.ADMIN_DELETE, entry.action)
        assertEquals(admin, entry.actor)
        assertEquals(owner, entry.ownerId)
    }

    @Test
    fun aTransferLogsTheNewOwnerAndWhoWasBefore() {
        val newOwner = UUID.randomUUID()
        TransferWarp(repo, coOwners, discoveries, effects, audit).execute(warp.id, newOwner, admin)
        val entry = audit.records.single()
        assertEquals(AuditAction.TRANSFER, entry.action)
        assertEquals(newOwner, entry.ownerId, "the entry shows the owner after the change")
        assertEquals(admin, entry.actor)
        assertTrue(entry.details.contains(owner.toString()))
    }

    @Test
    fun appointingAndRemovingACoOwnerAreLogged() {
        val helper = UUID.randomUUID()
        discoveries.add(Discovery(warp.id, helper, Instant.now()))
        AddCoOwner(coOwners, repo, discoveries, audit).execute(owner, warp.id, helper)
        RemoveCoOwner(coOwners, repo, notifications, audit).execute(owner, warp.id, helper)
        assertEquals(listOf(AuditAction.COOWNER_ADD, AuditAction.COOWNER_REMOVE), audit.records.map { it.action })
        assertTrue(audit.records.all { it.details.contains(helper.toString()) && it.actor == owner })
    }
}
