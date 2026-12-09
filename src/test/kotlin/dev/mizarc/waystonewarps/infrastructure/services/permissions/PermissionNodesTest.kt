package dev.mizarc.waystonewarps.infrastructure.services.permissions

import dev.mizarc.waystonewarps.infrastructure.services.PermissionNodes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The permission node rules (limit, cost, cooldown, timer) without Bukkit: highest or lowest wins, wildcard, negation. */
class PermissionNodesTest {
    private fun on(vararg nodes: String) = nodes.map { it to true }
    private fun limit(nodes: List<Pair<String, Boolean>>, wildcard: Boolean = false) = PermissionNodes.limit(wildcard) { nodes }
    private fun cost(nodes: List<Pair<String, Boolean>>, wildcard: Boolean = false) = PermissionNodes.cost(wildcard) { nodes }
    private fun cooldown(nodes: List<Pair<String, Boolean>>, wildcard: Boolean = false) = PermissionNodes.cooldown(wildcard) { nodes }
    private fun timer(nodes: List<Pair<String, Boolean>>, wildcard: Boolean = false) = PermissionNodes.timer(wildcard) { nodes }

    @Test fun highestLimitWins() = assertEquals(20, limit(on("waystonewarps.warp_limit.5", "waystonewarps.warp_limit.20", "waystonewarps.warp_limit.7")))
    @Test fun lowestCostWins() = assertEquals(0.5, cost(on("waystonewarps.teleport_cost.2", "waystonewarps.teleport_cost.0.5")))
    @Test fun lowestCooldownWins() = assertEquals(3, cooldown(on("waystonewarps.teleport_cooldown.30", "waystonewarps.teleport_cooldown.3")))
    @Test fun lowestTimerWins() = assertEquals(1, timer(on("waystonewarps.teleport_timer.4", "waystonewarps.teleport_timer.1")))

    @Test fun limitWildcardIsUnlimited() = assertEquals(Int.MAX_VALUE, limit(on("waystonewarps.warp_limit.5"), wildcard = true))
    @Test fun costWildcardIsFree() = assertEquals(0.0, cost(on("waystonewarps.teleport_cost.5"), wildcard = true))
    @Test fun cooldownWildcardIsZero() = assertEquals(0, cooldown(on("waystonewarps.teleport_cooldown.5"), wildcard = true))
    @Test fun timerWildcardIsInstant() = assertEquals(0, timer(on("waystonewarps.teleport_timer.5"), wildcard = true))

    @Test fun wildcardNeverReadsTheNodeList() {
        var read = false
        PermissionNodes.limit(true) { read = true; emptyList() }
        assertEquals(false, read, "the node list must stay untouched when the wildcard is granted")
    }

    @Test fun wildcardNodeTextIsNotANumber() = assertNull(limit(on("waystonewarps.warp_limit.*")))

    @Test fun negatedNodesAreIgnored() =
        assertEquals(5, limit(listOf("waystonewarps.warp_limit.50" to false, "waystonewarps.warp_limit.5" to true)))

    @Test fun onlyNegatedNodesGiveNull() = assertNull(cost(listOf("waystonewarps.teleport_cost.1" to false)))

    @Test fun nodeNamesIgnoreCase() = assertEquals(9, limit(on("WaystoneWarps.WARP_LIMIT.9")))

    @Test fun leadingZerosAreRead() = assertEquals(7, limit(on("waystonewarps.warp_limit.0007")))

    @Test fun costAcceptsDecimalsAndLeadingZeros() = assertEquals(2.5, cost(on("waystonewarps.teleport_cost.002.50")))

    @Test fun nonNumericSuffixIsIgnored() =
        assertEquals(4, limit(on("waystonewarps.warp_limit.abc", "waystonewarps.warp_limit.10x", "waystonewarps.warp_limit.-3", "waystonewarps.warp_limit.4")))

    @Test fun costRejectsTrailingDotAndExponent() = assertNull(cost(on("waystonewarps.teleport_cost.5.", "waystonewarps.teleport_cost.1e3")))

    @Test fun emptyNumberIsIgnored() = assertNull(cooldown(on("waystonewarps.teleport_cooldown.")))

    @Test fun otherPermissionsAreIgnored() = assertNull(limit(on("waystonewarps.teleport_cost.3", "essentials.fly", "")))

    @Test fun noNodeGivesNullSoTheConfigDefaultApplies() {
        assertNull(limit(emptyList()))
        assertNull(cost(emptyList()))
        assertNull(cooldown(emptyList()))
        assertNull(timer(emptyList()))
    }

    // DECISION: toIntOrNull makes a number above Int.MAX_VALUE count as no node (the player gets the config default).
    @Test fun limitAboveIntRangeIsIgnoredToday() = assertNull(limit(on("waystonewarps.warp_limit.2147483648")))

    @Test fun intMaxValueItselfIsAccepted() = assertEquals(Int.MAX_VALUE, limit(on("waystonewarps.warp_limit.2147483647")))

    @Test fun hugeLimitDoesNotHideASmallerValidOne() =
        assertEquals(3, limit(on("waystonewarps.warp_limit.99999999999999999999", "waystonewarps.warp_limit.3")))

    @Test fun hugeCooldownIsIgnoredSoTheLowestValidOneWins() =
        assertEquals(60, cooldown(on("waystonewarps.teleport_cooldown.4294967296", "waystonewarps.teleport_cooldown.60")))

    @Test fun nodeOrderDoesNotMatter() {
        val nodes = on("waystonewarps.warp_limit.1", "waystonewarps.warp_limit.9", "waystonewarps.warp_limit.4")
        assertEquals(limit(nodes), limit(nodes.reversed()))
    }
}
