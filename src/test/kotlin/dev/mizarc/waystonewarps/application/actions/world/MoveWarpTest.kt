package dev.mizarc.waystonewarps.application.actions.world

import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.results.MoveWarpResult
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The move radius is what stops "move item" being a free teleport, so its edges and the nether scale are pinned. */
class MoveWarpTest {
    private val owner = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val effects = TestWorldEffects()
    private val config = TestConfig().also { it.moveRadius = 10.0 }
    private val coOwners = TestCoOwners()
    private val action = MoveWarp(repo, effects, effects, effects, effects, config, coOwners)
    private val start = Position3D(0, 64, 0)
    private val warp = testWarpAt(owner, start, world).also { repo.add(it) }

    private fun move(to: Position3D, player: UUID = owner, fromNether: Boolean = false, toNether: Boolean = false,
                     bypass: Boolean = false) =
        action.execute(player, warp.id, world, to, fromNether, toNether, bypass)

    @Test
    fun unknownWarpIsNotFound() {
        assertEquals(MoveWarpResult.WARP_NOT_FOUND, action.execute(owner, UUID.randomUUID(), world, start, false, false))
    }

    @Test
    fun strangersCannotMoveIt() {
        assertEquals(MoveWarpResult.NOT_OWNER, move(Position3D(1, 64, 0), player = UUID.randomUUID()))
        assertEquals(start, warp.position)
        assertTrue(effects.calls.isEmpty())
    }

    @Test
    fun coOwnersCanMoveItButStillHitTheRadius() {
        val helper = UUID.randomUUID()
        coOwners.grant(warp.id, helper)
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(5, 64, 0), player = helper))
        assertEquals(MoveWarpResult.TOO_FAR, move(Position3D(500, 64, 0), player = helper))
    }

    @Test
    fun exactlyTheRadiusIsAllowedAndOneMoreIsNot() {
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(10, 64, 0)))
        warp.position = start
        assertEquals(MoveWarpResult.TOO_FAR, move(Position3D(11, 64, 0)))
    }

    @Test
    fun heightCountsTowardsTheDistance() {
        assertEquals(MoveWarpResult.TOO_FAR, move(Position3D(0, 75, 0)))
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(6, 72, 0))) // 6-8-10 triangle
    }

    @Test
    fun tooFarChangesNothing() {
        assertEquals(MoveWarpResult.TOO_FAR, move(Position3D(1000, 64, 1000)))
        assertEquals(start, warp.position)
        assertEquals(world, warp.worldId)
        assertTrue(effects.calls.isEmpty(), "no structure may be touched for a refused move")
    }

    @Test
    fun bypassPermissionIgnoresTheRadiusAndOwnership() {
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(5000, 64, 5000), player = UUID.randomUUID(), bypass = true))
    }

    @Test
    fun netherCoordinatesCountEightTimesAsFar() {
        // Walking 100 blocks in a nether-linked pair lands on the same overworld-equivalent spot...
        warp.position = Position3D(800, 64, 800)
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(100, 64, 100), toNether = true))
        // ...but moving 2 blocks inside the nether is 16 overworld blocks, which is past a radius of 10.
        warp.position = Position3D(100, 64, 100)
        assertEquals(MoveWarpResult.TOO_FAR, move(Position3D(102, 64, 100), fromNether = true, toNether = true))
        // And one block in the nether (8 blocks) is still inside it.
        assertEquals(MoveWarpResult.SUCCESS, move(Position3D(101, 64, 100), fromNether = true, toNether = true))
    }

    @Test
    fun successRebuildsTheStructureInTheNewPlaceAndTellsEveryone() {
        val newWorld = UUID.randomUUID()
        val target = Position3D(3, 64, 4)
        assertEquals(MoveWarpResult.SUCCESS, action.execute(owner, warp.id, newWorld, target, false, false))
        assertEquals(target, repo.getById(warp.id)!!.position)
        assertEquals(newWorld, repo.getById(warp.id)!!.worldId)
        assertEquals(
            listOf("destroyStructure", "spawnStructure", "updateHologram", "removeParticles", "spawnParticles", "warpModified"),
            effects.calls
        )
        val (old, new) = effects.lastModified!!
        assertEquals(start, old.position, "listeners must be given the OLD position to compare against")
        assertEquals(world, old.worldId)
        assertEquals(target, new.position)
    }
}
