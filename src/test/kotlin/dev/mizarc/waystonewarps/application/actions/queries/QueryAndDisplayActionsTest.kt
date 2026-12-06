package dev.mizarc.waystonewarps.application.actions.queries

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.TestWorlds
import dev.mizarc.waystonewarps.application.actions.administration.ListInvalidWarps
import dev.mizarc.waystonewarps.application.actions.coowner.ListCoOwners
import dev.mizarc.waystonewarps.application.actions.management.GetAllWarpSkins
import dev.mizarc.waystonewarps.application.actions.management.GetOwnedWarps
import dev.mizarc.waystonewarps.application.actions.teleport.LogPlayerMovement
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.actions.world.AddAllDisplays
import dev.mizarc.waystonewarps.application.actions.world.GetWarpAtPosition
import dev.mizarc.waystonewarps.application.actions.world.IsValidWarpBase
import dev.mizarc.waystonewarps.application.actions.world.RemoveAllDisplays
import dev.mizarc.waystonewarps.application.services.MovementMonitorService
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The small read-only and bulk actions: lookups, lists and the "redraw everything" pair. */
class QueryAndDisplayActionsTest {
    private val owner = UUID.randomUUID()
    private val repo = TestWarpRepository()

    // GetWarpAtPosition

    @Test
    fun aWarpIsFoundOnlyAtItsExactPositionInItsOwnWorld() {
        val world = UUID.randomUUID()
        val warp = testWarpAt(owner, Position3D(10, 64, -5), world).also { repo.add(it) }
        val find = GetWarpAtPosition(repo)
        assertEquals(warp.id, find.execute(Position3D(10, 64, -5), world)?.id)
        assertNull(find.execute(Position3D(10, 64, -5), UUID.randomUUID()), "same coordinates, other world")
        assertNull(find.execute(Position3D(10, 65, -5), world), "one block up")
    }

    // GetOwnedWarps

    @Test
    fun ownedWarpsAreOnlyTheOnesTheyOwn() {
        val mine = testWarp(owner).also { repo.add(it) }
        testWarp(UUID.randomUUID()).also { repo.add(it) }
        assertEquals(listOf(mine.id), GetOwnedWarps(repo).execute(owner).map { it.id })
        assertTrue(GetOwnedWarps(repo).execute(UUID.randomUUID()).isEmpty())
    }

    // ListCoOwners / GetWhitelistedPlayers

    @Test
    fun coOwnersAndWhitelistAreListedPerWarp() {
        val a = testWarp(owner).also { repo.add(it) }
        val b = testWarp(owner).also { repo.add(it) }
        val friend = UUID.randomUUID()
        val visitor = UUID.randomUUID()
        val coOwners = TestCoOwners().also { it.grant(a.id, friend) }
        val whitelists = TestWhitelists().also { it.add(Whitelist(a.id, visitor)) }
        assertEquals(listOf(friend), ListCoOwners(coOwners).execute(a.id))
        assertTrue(ListCoOwners(coOwners).execute(b.id).isEmpty())
        assertEquals(listOf(visitor), GetWhitelistedPlayers(whitelists).execute(a.id))
        assertTrue(GetWhitelistedPlayers(whitelists).execute(b.id).isEmpty())
    }

    // ListInvalidWarps

    @Test
    fun onlyWarpsInInvalidWorldsAreListedAsInvalid() {
        val deadWorld = UUID.randomUUID()
        val bad = testWarpAt(owner, Position3D(0, 0, 0), deadWorld).also { repo.add(it) }
        testWarpAt(owner, Position3D(1, 0, 0)).also { repo.add(it) }
        assertEquals(listOf(bad.id), ListInvalidWarps(repo, TestWorlds(setOf(deadWorld))).listAllInvalidWarps().map { it.id })
    }

    @Test
    fun noInvalidWorldsMeansNothingIsListed() {
        repo.add(testWarp(owner))
        assertTrue(ListInvalidWarps(repo, TestWorlds()).listAllInvalidWarps().isEmpty())
    }

    // IsValidWarpBase / GetAllWarpSkins

    private fun skin(key: String, base: String, cost: SkinCost) =
        Skin(key, "p", null, listOf("STONE", "STONE", base, "STONE", "STONE"), base, cost)

    private fun source(vararg skins: Skin): SkinCatalogSource {
        val built = SkinCatalog(listOf(SkinPack("p", "p", "", "STONE", skins.toList())))
        return object : SkinCatalogSource { override val catalog = built }
    }

    @Test
    fun aBaseBlockIsValidOnlyForSkinsBuildableByHand() {
        val valid = IsValidWarpBase(source(
            skin("free", "GOLD_BLOCK", SkinCost.FREE),
            skin("own", "IRON_BLOCK", SkinCost.self("IRON_BLOCK")),
            skin("paid", "DIAMOND_BLOCK", SkinCost(SkinCostType.XP_LEVELS, null, 5.0))
        ))
        assertTrue(valid.execute("GOLD_BLOCK"))
        assertTrue(valid.execute("iron_block"), "the block name is matched without regard to case")
        assertFalse(valid.execute("DIAMOND_BLOCK"), "a skin that must be paid for in the menu cannot be built by hand")
        assertFalse(valid.execute("DIRT"))
    }

    @Test
    fun anEmptyCatalogAcceptsNoBase() {
        assertFalse(IsValidWarpBase(source()).execute("STONE"))
    }

    @Test
    fun getAllSkinsHandsBackTheCurrentCatalog() {
        val src = source(skin("a", "STONE", SkinCost.FREE))
        assertSame(src.catalog, GetAllWarpSkins(src).execute())
    }

    // AddAllDisplays / RemoveAllDisplays

    @Test
    fun addingDisplaysBuildsTheStructureAndHologramOfEveryWarp() {
        repeat(2) { repo.add(testWarp(owner)) }
        val effects = TestWorldEffects()
        AddAllDisplays(repo, effects, effects).execute()
        assertEquals(listOf("spawnStructure", "spawnHologram", "spawnStructure", "spawnHologram"), effects.calls)
    }

    @Test
    fun removingDisplaysRevertsTheStructureAndHologramOfEveryWarpButKeepsTheWarps() {
        repeat(2) { repo.add(testWarp(owner)) }
        val effects = TestWorldEffects()
        RemoveAllDisplays(repo, effects, effects).execute()
        assertEquals(listOf("revertStructure", "removeHologram", "revertStructure", "removeHologram"), effects.calls)
        assertEquals(2, repo.warps.size, "removing the displays must not delete the waystones")
    }

    /** Effects that only consider the waystones in [loaded] chunks to be set up, and only build each one once. */
    private class LazyEffects(var loaded: Boolean = true) : TestWorldEffects() {
        private val built = mutableSetOf<UUID>()
        override fun isLoaded(warp: dev.mizarc.waystonewarps.domain.warps.Warp) = loaded
        override fun ensureStructure(warp: dev.mizarc.waystonewarps.domain.warps.Warp): Boolean {
            if (!built.add(warp.id)) return false
            return super.ensureStructure(warp)
        }
    }

    @Test
    fun waystonesInUnloadedChunksAreLeftAloneWhenAddingAndRemovingDisplays() {
        repeat(2) { repo.add(testWarp(owner)) }
        val effects = LazyEffects(loaded = false)
        AddAllDisplays(repo, effects, effects).execute()
        RemoveAllDisplays(repo, effects, effects).execute()
        assertTrue(effects.calls.isEmpty(), "nothing may be touched when its chunk is not loaded")
    }

    @Test
    fun aWaystoneThatIsAlreadyBuiltIsNotBuiltAgain() {
        repo.add(testWarp(owner))
        val effects = LazyEffects()
        val action = AddAllDisplays(repo, effects, effects)
        action.execute()
        action.execute()
        assertEquals(listOf("spawnStructure", "spawnHologram"), effects.calls)
    }

    @Test
    fun loadingAChunkOnlySetsUpTheWaystonesInThatChunk() {
        val world = UUID.randomUUID()
        val inChunk = testWarpAt(owner, Position3D(17, 64, 33), world)       // chunk (1, 2)
        val sameChunk = testWarpAt(owner, Position3D(31, 70, 47), world)     // chunk (1, 2)
        val neighbour = testWarpAt(owner, Position3D(32, 64, 33), world)     // chunk (2, 2)
        val otherWorld = testWarpAt(owner, Position3D(17, 64, 33))           // chunk (1, 2) of another world
        val negative = testWarpAt(owner, Position3D(-1, 64, -16), world)     // chunk (-1, -1)
        listOf(inChunk, sameChunk, neighbour, otherWorld, negative).forEach { repo.add(it) }

        val effects = LazyEffects()
        AddAllDisplays(repo, effects, effects).executeForChunk(world, 1, 2)
        assertEquals(listOf("spawnStructure", "spawnHologram", "spawnStructure", "spawnHologram"), effects.calls)

        val negativeEffects = LazyEffects()
        AddAllDisplays(repo, negativeEffects, negativeEffects).executeForChunk(world, -1, -1)
        assertEquals(listOf("spawnStructure", "spawnHologram"), negativeEffects.calls)
    }

    @Test
    fun noWarpsMeansNoDisplayWork() {
        val effects = TestWorldEffects()
        AddAllDisplays(repo, effects, effects).execute()
        RemoveAllDisplays(repo, effects, effects).execute()
        assertTrue(effects.calls.isEmpty())
    }

    // LogPlayerMovement

    @Test
    fun loggingMovementPassesThePlayerOn() {
        val logged = mutableListOf<UUID>()
        val service = object : MovementMonitorService {
            override fun monitorPlayerMovement(playerId: UUID, onMove: () -> Unit) {}
            override fun stopMonitoringPlayer(playerId: UUID) {}
            override fun logPlayerMovement(playerId: UUID) { logged += playerId }
        }
        val player = UUID.randomUUID()
        LogPlayerMovement(service).execute(player)
        assertEquals(listOf(player), logged)
    }
}
