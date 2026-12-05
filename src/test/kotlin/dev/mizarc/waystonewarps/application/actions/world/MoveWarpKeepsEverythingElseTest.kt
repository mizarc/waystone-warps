package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.MoveWarpResult
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Moving a waystone is only a change of place: it costs nothing and refunds nothing, and what the owner paid to place
 * it, its skin, name, access and group all stay exactly as they were (so breaking it later still refunds the same).
 */
class MoveWarpKeepsEverythingElseTest {
    private val owner = UUID.randomUUID()
    private val oldWorld = UUID.randomUUID()
    private val newWorld = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val effects = TestWorldEffects()
    private val coOwners = TestCoOwners()
    private val action = MoveWarp(repo, effects, effects, effects, effects, TestConfig().also { it.moveRadius = 50.0 }, coOwners)

    @Test
    fun onlyTheWorldAndPositionChange() {
        val group = UUID.randomUUID()
        val warp = testWarpAt(owner, Position3D(0, 64, 0), oldWorld, "Home").also {
            it.paidCost = "paid-record"
            it.skinPaidCost = "skin-record"
            it.accessLevel = WarpAccess.PRIVATE
            it.groupId = group
            it.icon = "DIAMOND"
            repo.add(it)
        }

        val result = action.execute(owner, warp.id, newWorld, Position3D(5, 64, 5), false, false)

        assertEquals(MoveWarpResult.SUCCESS, result)
        val moved = repo.getById(warp.id)!!
        assertEquals(newWorld, moved.worldId)
        assertEquals(Position3D(5, 64, 5), moved.position)
        assertEquals("paid-record", moved.paidCost, "the refund record must survive a move")
        assertEquals("skin-record", moved.skinPaidCost)
        assertEquals(WarpAccess.PRIVATE, moved.accessLevel)
        assertEquals(group, moved.groupId)
        assertEquals("Home", moved.name)
        assertEquals("DIAMOND", moved.icon)
        assertEquals(owner, moved.playerId)
    }

    @Test
    fun theModifiedEventCarriesTheOldAndNewPlace() {
        val warp = testWarpAt(owner, Position3D(0, 64, 0), oldWorld).also { repo.add(it) }
        action.execute(owner, warp.id, newWorld, Position3D(3, 64, 0), false, false)
        val (old, new) = effects.lastModified!!
        assertEquals(Position3D(0, 64, 0), old.position)
        assertEquals(oldWorld, old.worldId)
        assertEquals(Position3D(3, 64, 0), new.position)
        assertEquals(newWorld, new.worldId)
    }

    @Test
    fun aRefusedMoveLeavesTheRefundRecordAndPlaceAlone() {
        val warp = testWarpAt(owner, Position3D(0, 64, 0), oldWorld).also { it.paidCost = "paid-record"; repo.add(it) }
        val result = action.execute(UUID.randomUUID(), warp.id, newWorld, Position3D(1, 64, 0), false, false)
        assertEquals(MoveWarpResult.NOT_OWNER, result)
        assertEquals("paid-record", warp.paidCost)
        assertEquals(oldWorld, warp.worldId)
    }
}
