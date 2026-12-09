package dev.mizarc.waystonewarps.bukkitcp.config

import dev.mizarc.waystonewarps.bukkitcp.config.ConfigTestSupport.bundled
import dev.mizarc.waystonewarps.bukkitcp.config.ConfigTestSupport.latest
import dev.mizarc.waystonewarps.bukkitcp.config.ConfigTestSupport.upgrade
import dev.mizarc.waystonewarps.infrastructure.config.ConfigMigrator
import dev.mizarc.waystonewarps.infrastructure.config.ConfigUpgrader
import org.bukkit.configuration.file.YamlConfiguration
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The special cases of the config upgrade: newer files, existing backups, empty files, unknown keys, renames, failures. */
class ConfigUpgradeSpecialsTest {
    private fun withVersion(version: Int): String = bundled().apply { set(ConfigMigrator.VERSION_KEY, version) }.saveToString()

    @Test
    fun aFileFromANewerPluginIsLeftAloneWithAWarning() {
        val text = withVersion(latest() + 5)
        upgrade(text) { run ->
            assertEquals(ConfigUpgrader.Outcome.KEPT_NEWER, run.result.outcome)
            assertEquals(text, run.file.readText())
            assertEquals(listOf("config.yml"), run.dir.list()!!.toList(), "no backup for a file that is not touched")
            assertTrue(run.log.any { it.startsWith("WARNING") }, "no warning in ${run.log}")
        }
    }

    @Test
    fun aFileOnTheCurrentVersionKeepsAKeyTheAdminDeleted() {
        val text = bundled().apply { set("warp_limit", null) }.saveToString()
        upgrade(text) { run ->
            assertEquals(ConfigUpgrader.Outcome.UP_TO_DATE, run.result.outcome)
            assertFalse(run.reload().contains("warp_limit"))
        }
    }

    @Test
    fun anExistingBackupIsNeverOverwritten() {
        val current = latest() - 1
        upgrade(ConfigTestSupport.oneBehind(), beforeRun = { File(it, "config.yml.backup-v$current").writeText("keep me") }) { run ->
            assertEquals("keep me", File(run.dir, "config.yml.backup-v$current").readText())
            assertEquals(ConfigUpgrader.Outcome.UPDATED, run.result.outcome)
        }
    }

    @Test
    fun anEmptyFileGetsEveryKeyAndAnEmptyBackup() {
        upgrade("") { run ->
            val saved = run.reload()
            assertTrue(bundled().getKeys(true).all { saved.contains(it) })
            assertEquals("", run.result.backup!!.readText())
        }
    }

    @Test
    fun keysThePluginDoesNotKnowAreLeftAlone() {
        val text = YamlConfiguration().also { it.loadFromString(ConfigTestSupport.oneBehind()) }
            .apply { set("my_custom.thing", 42); set("my_note", "hello") }.saveToString()
        upgrade(text) { run ->
            val saved = run.reload()
            assertEquals(42, saved.getInt("my_custom.thing"))
            assertEquals("hello", saved.getString("my_note"))
        }
    }

    @Test
    fun anOldInlinePlatformListStaysTheListTheAdminWrote() {
        upgrade(ConfigTestSupport.ancient()) { run ->
            assertEquals(listOf("AIR", "WATER"), run.reload().getStringList("platform_replace_blocks"))
        }
    }

    @Test
    fun migrationsAtOrBelowTheCurrentVersionDoNotRunAgain() {
        upgrade(ConfigTestSupport.oneBehind()) { run -> assertEquals(emptyList(), run.result.applied) }
    }

    @Test
    fun aMigrationAboveTheBundledVersionDoesNotRun() {
        val future = listOf(ConfigMigrator.Migration(latest() + 1, "future") { _, _ -> error("must not run") })
        upgrade(ConfigTestSupport.oneBehind(), migrations = future) { run -> assertEquals(emptyList(), run.result.applied) }
    }

    @Test
    fun aRenameMigrationMovesTheValueAndTheOldKeyIsNotRefilled() {
        val next = latest() + 1
        val newer = bundled().apply { set(ConfigMigrator.VERSION_KEY, next); set("warp_limit", null); set("warp_cap", 3) }
        val rename = ConfigMigrator.Migration(next, "rename") { c, _ -> ConfigMigrator.renameKey(c, "warp_limit", "warp_cap") }
        upgrade(ConfigTestSupport.oneBehind(), bundled = newer, migrations = listOf(rename)) { run ->
            val saved = run.reload()
            assertEquals(11, saved.getInt("warp_cap"))
            assertFalse(saved.contains("warp_limit"))
            assertEquals(listOf(next), run.result.applied)
        }
    }

    @Test
    fun renamingNeverOverwritesAValueAlreadyAtTheNewKey() {
        val config = YamlConfiguration().apply { set("old", 1); set("new", 2) }
        ConfigMigrator.renameKey(config, "old", "new")
        assertEquals(2, config.getInt("new"))
        assertFalse(config.contains("old"))
        ConfigMigrator.renameKey(config, "missing", "other")
        assertFalse(config.contains("other"))
    }

    @Test
    fun aFailingMigrationPropagatesAfterTheBackupWasMadeAndBeforeAnythingIsSaved() {
        var backupExisted = false
        val boom = ConfigMigrator.Migration(latest(), "boom") { _, ctx ->
            backupExisted = File(ctx.dataFolder, "config.yml.backup-v${latest() - 1}").isFile
            throw IllegalStateException("boom")
        }
        assertFailsWith<IllegalStateException> { upgrade(ConfigTestSupport.oneBehind(), migrations = listOf(boom)) { } }
        assertTrue(backupExisted, "the backup must exist before the first migration runs")
    }
}
