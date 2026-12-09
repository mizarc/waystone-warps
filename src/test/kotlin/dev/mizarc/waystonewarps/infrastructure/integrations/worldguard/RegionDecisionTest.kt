package dev.mizarc.waystonewarps.infrastructure.integrations.worldguard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The fail-open decision behind the WorldGuard flags: what allows without a query, what the query decides, warn once. */
class RegionDecisionTest {
    private val warnings = ArrayList<String>()
    private val calls = ArrayList<String>()
    private val decision = RegionDecision { warnings += it }

    private fun decide(
        flag: String? = "flag", player: String? = "player", bypass: Boolean = false, world: String? = "world",
        query: Boolean = false, queryThrows: Throwable? = null, flagThrows: Throwable? = null
    ): Boolean = decision.decide(
        flag = { calls += "flag"; flagThrows?.let { throw it }; flag },
        player = { calls += "player"; player },
        hasBypass = { calls += "bypass"; bypass },
        world = { calls += "world"; world },
        query = { _, _, _ -> calls += "query"; queryThrows?.let { throw it }; query }
    )

    @Test
    fun anUnregisteredFlagAllowsWithoutAskingAnythingElse() {
        assertTrue(decide(flag = null))
        assertEquals(listOf("flag"), calls)
    }

    @Test
    fun anOfflinePlayerIsAllowed() {
        assertTrue(decide(player = null))
        assertEquals(listOf("flag", "player"), calls)
    }

    @Test
    fun theBypassPermissionAllowsBeforeTheWorldAndTheQuery() {
        assertTrue(decide(bypass = true))
        assertEquals(listOf("flag", "player", "bypass"), calls)
    }

    @Test
    fun anUnknownWorldIsAllowed() {
        assertTrue(decide(world = null))
        assertEquals(listOf("flag", "player", "bypass", "world"), calls)
    }

    @Test
    fun theQueryResultDecidesOtherwise() {
        assertFalse(decide(query = false))
        assertTrue(decide(query = true))
    }

    @Test
    fun aFailureAllowsAndWarnsOnce() {
        assertTrue(decide(queryThrows = IllegalStateException("registry locked")))
        assertEquals(1, warnings.size)
        assertTrue("registry locked" in warnings[0])
    }

    @Test
    fun aSecondFailureAllowsWithoutWarningAgain() {
        decide(queryThrows = IllegalStateException("first"))
        assertTrue(decide(queryThrows = IllegalStateException("second")))
        assertTrue(decide(flagThrows = IllegalStateException("third")))
        assertEquals(1, warnings.size)
    }

    @Test
    fun aLinkageErrorFromAMissingWorldGuardClassIsCaughtToo() {
        assertTrue(decide(queryThrows = NoClassDefFoundError("com/sk89q/worldguard/WorldGuard")))
        assertEquals(1, warnings.size)
    }

    @Test
    fun aFailureWithoutAMessageStillWarnsWithTheThrowable() {
        decide(queryThrows = IllegalStateException())
        assertTrue("IllegalStateException" in warnings.single())
    }

    @Test
    fun eachDecisionObjectWarnsForItself() {
        val other = ArrayList<String>()
        val second = RegionDecision { other += it }
        decide(queryThrows = IllegalStateException("a"))
        second.decide(flag = { throw IllegalStateException("b") }, player = { "p" }, hasBypass = { false }, world = { "w" }, query = { _: String, _: String, _: String -> true })
        assertEquals(1, warnings.size)
        assertEquals(1, other.size)
    }
}
