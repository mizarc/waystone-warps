package dev.mizarc.waystonewarps.infrastructure.integrations.plan

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlanLegacyEntryTest {
    @Test
    fun onlyAnUpdateFrom190CleansTheOldEntry() {
        assertTrue(PlanLegacyEntry.isNeeded(23))
        assertFalse(PlanLegacyEntry.isNeeded(null)) // fresh install
        assertFalse(PlanLegacyEntry.isNeeded(0)) // config without a version
        assertFalse(PlanLegacyEntry.isNeeded(22)) // before Plan support
        assertFalse(PlanLegacyEntry.isNeeded(24))
        assertFalse(PlanLegacyEntry.isNeeded(25))
    }
}
