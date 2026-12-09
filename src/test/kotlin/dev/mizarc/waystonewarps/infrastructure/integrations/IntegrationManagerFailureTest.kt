package dev.mizarc.waystonewarps.infrastructure.integrations

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** More failure paths of the integration manager: linkage errors, a failing clean-up, retry on reload, start order. */
class IntegrationManagerFailureTest {
    private val log = ArrayList<String>()
    private val warnings = ArrayList<String>()

    private class Probe(val name: String, val log: MutableList<String>, val failStart: Throwable? = null, val failStop: Boolean = false) : PluginIntegration {
        override fun enable() { log += "enable $name"; failStart?.let { throw it } }
        override fun disable() { log += "disable $name"; if (failStop) throw IllegalStateException("stuck") }
    }

    private fun manager(vararg entries: IntegrationEntry) =
        IntegrationManager(entries.toList(), { true }, { true }, { }, { warnings += it })

    private fun entry(name: String, make: () -> PluginIntegration = { Probe(name, log) }) = IntegrationEntry(name, name.lowercase(), name, "markers", make)

    @Test
    fun aMissingClassWhileCreatingIsCaughtAndTheOthersStillStart() {
        val m = manager(entry("A") { throw NoClassDefFoundError("de/bluecolored/Missing") }, entry("B"))
        m.enableAll()
        assertEquals(listOf("B"), m.activeNames())
        assertEquals(1, warnings.size)
    }

    @Test
    fun aStartThatFailsAndCannotBeCleanedUpStillOnlyWarnsOnceAndKeepsGoing() {
        val m = manager(entry("A") { Probe("A", log, failStart = IllegalStateException("no api"), failStop = true) }, entry("B"))
        m.enableAll()
        assertEquals(listOf("B"), m.activeNames())
        assertEquals(1, warnings.size)
        assertEquals(listOf("enable A", "disable A", "enable B"), log)
    }

    @Test
    fun anIntegrationThatFailedToStartIsTriedAgainOnReload() {
        var attempts = 0
        val m = manager(entry("A") { Probe("A", log, failStart = if (attempts++ == 0) IllegalStateException("late") else null) })
        m.enableAll()
        assertTrue(m.activeNames().isEmpty())
        m.reload()
        assertEquals(listOf("A"), m.activeNames())
        assertEquals(2, attempts)
    }

    @Test
    fun activeNamesFollowTheStartOrderAndDisableAllEmptiesThem() {
        val m = manager(entry("B"), entry("A"), entry("C"))
        m.enableAll()
        assertEquals(listOf("B", "A", "C"), m.activeNames())
        m.disableAll()
        assertTrue(m.activeNames().isEmpty())
        assertEquals(listOf("disable C", "disable A", "disable B"), log.filter { it.startsWith("disable") })
    }

    @Test
    fun disableAllWithNothingRunningDoesNothing() {
        manager(entry("A")).disableAll()
        assertTrue(log.isEmpty() && warnings.isEmpty())
    }
}
