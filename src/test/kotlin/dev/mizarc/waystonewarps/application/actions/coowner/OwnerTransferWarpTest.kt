package dev.mizarc.waystonewarps.application.actions.coowner

import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.results.OwnerTransferResult
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** An owner giving their own waystone away: who may, to whom, and what is refused. */
class OwnerTransferWarpTest {
    private val owner = UUID.randomUUID()
    private val friend = UUID.randomUUID()
    private val stranger = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val coOwners = TestCoOwners()
    private val discoveries = TestDiscoveries()
    private val effects = TestWorldEffects()
    private val audit = TestAuditLog()
    private var enabled = true

    private val transfer = TransferWarp(repo, coOwners, discoveries, effects, audit)
    private val ownerTransfer = OwnerTransferWarp(repo, coOwners, discoveries, transfer, enabled = { enabled })

    private fun add(name: String = "Home", ownerId: UUID = owner) = testWarp(ownerId, name).also { repo.add(it) }

    private fun discover(warpId: UUID, playerId: UUID) =
        discoveries.add(Discovery(warpId, playerId, Instant.now()))

    @Test
    fun theOwnerCanGiveItToAPlayerWhoDiscoveredIt() {
        val warp = add()
        warp.paidCost = "ITEM|DIAMOND||5.0|"
        discover(warp.id, friend)

        val result = assertIs<OwnerTransferResult.Success>(ownerTransfer.execute(owner, warp.id, friend))
        assertEquals(owner, result.previousOwnerId)
        val saved = repo.getById(warp.id)!!
        assertEquals(friend, saved.playerId)
        assertNull(saved.paidCost, "the same rules as the admin transfer: nothing left to refund")
        assertEquals(AuditAction.TRANSFER, audit.records.single().action)
        assertEquals(owner, audit.records.single().actor, "the old owner is the actor")
    }

    @Test
    fun aCoOwnerCanReceiveItEvenWithoutADiscoveryRowAndStopsBeingACoOwner() {
        val warp = add()
        coOwners.grant(warp.id, friend)

        assertIs<OwnerTransferResult.Success>(ownerTransfer.execute(owner, warp.id, friend))
        assertEquals(friend, repo.getById(warp.id)!!.playerId)
        assertTrue(!coOwners.isCoOwner(warp.id, friend))
    }

    @Test
    fun aPlayerWhoNeverDiscoveredItCannotReceiveIt() {
        val warp = add()
        assertEquals(OwnerTransferResult.NotEligible, ownerTransfer.execute(owner, warp.id, stranger))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
        assertTrue(audit.records.isEmpty())
    }

    @Test
    fun onlyTheOwnerMayGiveItAwayNotACoOwner() {
        val warp = add()
        coOwners.grant(warp.id, friend)
        discover(warp.id, stranger)
        assertEquals(OwnerTransferResult.NotOwner, ownerTransfer.execute(friend, warp.id, stranger))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
    }

    @Test
    fun givingItToYourselfOrAnUnknownWaystoneChangesNothing() {
        val warp = add()
        assertEquals(OwnerTransferResult.SameOwner, ownerTransfer.execute(owner, warp.id, owner))
        assertEquals(OwnerTransferResult.WarpNotFound, ownerTransfer.execute(owner, UUID.randomUUID(), friend))
        assertTrue(audit.records.isEmpty())
    }

    @Test
    fun itIsRefusedWhenTheNewOwnerAlreadyHasAWaystoneWithThatName() {
        val warp = add("Home")
        discover(warp.id, friend)
        repo.add(testWarp(friend, "Home"))
        assertEquals(OwnerTransferResult.NameTaken, ownerTransfer.execute(owner, warp.id, friend))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
    }

    @Test
    fun nothingHappensWhenTheOptionIsOff() {
        val warp = add()
        discover(warp.id, friend)
        enabled = false
        assertEquals(OwnerTransferResult.Disabled, ownerTransfer.execute(owner, warp.id, friend))
        assertEquals(owner, repo.getById(warp.id)!!.playerId)
    }

    @Test
    fun candidatesAreCoOwnersAndDiscoverersWithoutTheOwnerOrDuplicates() {
        val warp = add()
        discover(warp.id, owner)
        discover(warp.id, friend)
        discover(warp.id, stranger)
        coOwners.grant(warp.id, friend)
        assertEquals(setOf(friend, stranger), ownerTransfer.candidates(warp.id))
        assertTrue(ownerTransfer.candidates(UUID.randomUUID()).isEmpty())
    }
}
