package dev.mizarc.waystonewarps.application.services

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RegionRulesTest {
    private val id = UUID.randomUUID()

    private class Recording(private val answer: Boolean) : RegionRules {
        val asked = mutableListOf<RegionFlag>()
        override fun allows(flag: RegionFlag, playerId: UUID, worldId: UUID, x: Int, y: Int, z: Int): Boolean {
            asked += flag
            return answer
        }
    }

    @Test
    fun allowAllAllowsEveryFlag() {
        for (flag in RegionFlag.entries) assertTrue(AllowAllRegionRules.allows(flag, id, id, 0, 0, 0))
    }

    @Test
    fun aSwitchableRuleAllowsUntilADelegateIsSetAndFollowsSwaps() {
        val rules = SwitchableRegionRules()
        assertTrue(rules.allows(RegionFlag.USE, id, id, 1, 2, 3))

        val deny = Recording(false)
        rules.delegate = deny
        assertFalse(rules.allows(RegionFlag.CREATE, id, id, 1, 2, 3))
        assertEquals(listOf(RegionFlag.CREATE), deny.asked)

        rules.delegate = AllowAllRegionRules
        assertTrue(rules.allows(RegionFlag.DISCOVER, id, id, 1, 2, 3))
    }
}
