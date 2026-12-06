package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The list behind the admin waystone menu: search, scope and order. */
class FindWarpsBrowseTest {
    private val alice = UUID.randomUUID()
    private val bob = UUID.randomUUID()
    private val world = UUID.randomUUID()
    private val otherWorld = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val find = FindWarps(repo)
    private val names = mapOf(alice to "Alice", bob to "Bob")

    private fun add(name: String, x: Int = 0, owner: UUID = alice, inWorld: UUID = world) =
        testWarpAt(owner, Position3D(x, 64, 0), inWorld, name).also { repo.add(it) }

    private fun browse(
        query: String = "",
        scope: FindWarps.BrowseScope = FindWarps.BrowseScope.ALL,
        origin: WorldPoint? = null,
        radius: Double = 100.0
    ) = find.browse(query, scope, origin, radius) { names[it] }

    private fun listed(entries: List<FindWarps.BrowseEntry>) = entries.map { it.warp.name }

    private val here get() = WorldPoint(world, 0.5, 64.5, 0.5)

    @Test
    fun everythingIsListedByNameThenOwner() {
        add("Zed"); add("apple", owner = bob); add("Apple", owner = alice); add("Mid")
        assertEquals(listOf("Apple", "apple", "Mid", "Zed"), listed(browse()))
        assertEquals(alice, browse().first().warp.playerId, "same name: the owner's name decides")
    }

    @Test
    fun aWordMatchesTheNameOrTheOwnerAndIgnoresCapitals() {
        add("Red Base", owner = alice); add("Blue Base", owner = bob); add("Farm", owner = bob)
        assertEquals(listOf("Red Base"), listed(browse("RED")))
        assertEquals(listOf("Blue Base", "Farm"), listed(browse("bob")))
        assertEquals(listOf("Blue Base"), listed(browse("bob base")), "every word has to match something")
        assertTrue(browse("bob red").isEmpty())
    }

    @Test
    fun colourCodesInANameAreNotSearched() {
        add("\u00a7cRed Base")
        assertEquals(1, browse("red").size)
        assertTrue(browse("\u00a7").isEmpty(), "the section sign of the colour code is not part of the name")
    }

    @Test
    fun anIdMatchesFromFourCharactersOnly() {
        val warp = add("Zzz", owner = UUID.randomUUID()) // an owner with no name, and a name without hex digits
        val id = warp.id.toString()
        add("Zzzz", owner = UUID.randomUUID())
        assertEquals(listOf(warp.id), browse(id.take(6)).map { it.warp.id })
        assertEquals(listOf(warp.id), browse(id.replace("-", "").take(8)).map { it.warp.id }, "dashes do not matter")
        assertTrue(browse(id.take(3)).isEmpty(), "three characters are too few for an id")
    }

    @Test
    fun thisWorldKeepsOnlyTheViewersWorld() {
        add("Here"); add("There", inWorld = otherWorld)
        assertEquals(listOf("Here"), listed(browse(scope = FindWarps.BrowseScope.THIS_WORLD, origin = here)))
        assertEquals(listOf("Here", "There"), listed(browse(origin = here)), "ALL still shows both")
    }

    @Test
    fun nearKeepsTheRadiusAndSortsByDistanceWithTheDistanceFilledIn() {
        add("Far", 80); add("Near", 5); add("Middle", 30); add("Too far", 500); add("Elsewhere", 1, inWorld = otherWorld)
        val found = browse(scope = FindWarps.BrowseScope.NEAR, origin = here, radius = 100.0)
        assertEquals(listOf("Near", "Middle", "Far"), listed(found))
        assertTrue(found.all { it.distance != null })
        assertTrue(found[0].distance!! < found[1].distance!!)
    }

    @Test
    fun distanceIsKnownInTheSameWorldAndMissingElsewhere() {
        add("Here", 10); add("There", inWorld = otherWorld)
        val all = browse(origin = here).associateBy { it.warp.name }
        assertNotNull(all.getValue("Here").distance)
        assertNull(all.getValue("There").distance)
    }

    @Test
    fun withoutAnOriginEveryScopeShowsEverything() {
        add("A"); add("B", inWorld = otherWorld)
        for (scope in FindWarps.BrowseScope.entries) assertEquals(2, browse(scope = scope).size, scope.name)
    }

    @Test
    fun searchAndScopeWorkTogether() {
        add("Camp", 5); add("Camp two", 500); add("Farm", 6)
        assertEquals(listOf("Camp"), listed(browse("camp", FindWarps.BrowseScope.NEAR, here, 100.0)))
    }

    @Test
    fun byIdFindsOnlyAnExistingWaystone() {
        val warp = add("X")
        assertEquals(warp.id, find.byId(warp.id)?.id)
        assertNull(find.byId(UUID.randomUUID()))
    }
}
