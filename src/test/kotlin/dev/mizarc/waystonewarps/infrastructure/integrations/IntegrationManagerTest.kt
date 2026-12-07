package dev.mizarc.waystonewarps.infrastructure.integrations

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which integrations run, and that a broken one never stops the others. */
class IntegrationManagerTest {
    private class Fake(
        val name: String, val log: MutableList<String>,
        val failOnEnable: Boolean = false, val failOnDisable: Boolean = false
    ) : PluginIntegration {
        override fun enable() {
            log += "enable $name"
            if (failOnEnable) throw IllegalStateException("boom")
        }

        override fun disable() {
            log += "disable $name"
            if (failOnDisable) throw IllegalStateException("stuck")
        }
    }

    private val log = ArrayList<String>()
    private val infos = ArrayList<String>()
    private val warnings = ArrayList<String>()
    private val created = ArrayList<String>()
    private val installed = mutableSetOf("A", "B", "C")
    private val enabledKeys = mutableSetOf("a", "b", "c")

    private fun entry(plugin: String, key: String, fail: Boolean = false, failDisable: Boolean = false, createFails: Boolean = false) =
        IntegrationEntry(plugin, key, plugin, "markers") {
            created += plugin
            if (createFails) throw IllegalStateException("cannot create")
            Fake(plugin, log, failOnEnable = fail, failOnDisable = failDisable)
        }

    private fun manager(vararg entries: IntegrationEntry) = IntegrationManager(
        entries.toList(), { it in installed }, { it in enabledKeys }, { infos += it }, { warnings += it }
    )

    @Test
    fun anIntegrationSwitchedOffInTheConfigIsNeverCreated() {
        enabledKeys -= "b"
        manager(entry("A", "a"), entry("B", "b")).enableAll()
        assertEquals(listOf("A"), created)
    }

    @Test
    fun aMissingPluginIsSilent() {
        installed -= "B"
        manager(entry("A", "a"), entry("B", "b")).enableAll()
        assertEquals(listOf("A"), created)
        assertTrue(warnings.isEmpty())
        assertEquals(1, infos.size)
        assertTrue("A detected" in infos[0] && "markers enabled" in infos[0])
    }

    @Test
    fun anIntegrationThatFailsToStartIsLoggedCleanedUpAndTheOthersStillStart() {
        val manager = manager(entry("A", "a", fail = true), entry("B", "b"))
        manager.enableAll()
        assertEquals(listOf("enable A", "disable A", "enable B"), log)
        assertEquals(1, warnings.size)
        assertTrue("boom" in warnings[0])
        assertEquals(listOf("B"), manager.activeNames())
    }

    @Test
    fun anIntegrationThatCannotBeCreatedIsLoggedAndSkipped() {
        val manager = manager(entry("A", "a", createFails = true), entry("B", "b"))
        manager.enableAll()
        assertEquals(1, warnings.size)
        assertEquals(listOf("B"), manager.activeNames())
    }

    @Test
    fun runningIntegrationsAreNotCreatedAgainByASecondEnableAll() {
        val manager = manager(entry("A", "a"))
        manager.enableAll()
        manager.enableAll()
        assertEquals(listOf("A"), created)
    }

    @Test
    fun disableAllStopsTheLastStartedFirstAndOneFailureDoesNotKeepTheRestRunning() {
        val manager = manager(entry("A", "a"), entry("B", "b", failDisable = true), entry("C", "c"))
        manager.enableAll()
        log.clear()
        manager.disableAll()
        assertEquals(listOf("disable C", "disable B", "disable A"), log)
        assertEquals(1, warnings.size)
        assertTrue(manager.activeNames().isEmpty())
    }

    @Test
    fun reloadAppliesTheCurrentConfig() {
        val manager = manager(entry("A", "a"), entry("B", "b"))
        manager.enableAll()
        enabledKeys -= "a"
        manager.reload()
        assertEquals(listOf("B"), manager.activeNames())
        enabledKeys += "a"
        manager.reload()
        assertEquals(listOf("A", "B"), manager.activeNames())
    }
}
