package dev.mizarc.waystonewarps.bukkitcp.config

import dev.mizarc.waystonewarps.bukkitcp.config.ConfigTestSupport.fixtures
import dev.mizarc.waystonewarps.bukkitcp.config.ConfigTestSupport.upgrade
import dev.mizarc.waystonewarps.infrastructure.config.ConfigMigrator
import dev.mizarc.waystonewarps.infrastructure.config.ConfigUpgrader
import org.bukkit.configuration.file.YamlConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Upgrades old config.yml fixtures (built from the bundled file, plus any real ones) and checks the rules that must always hold. */
class ConfigGoldenTest {
    @Test
    fun everyFixtureEndsWithEveryCurrentKey() {
        val bundled = ConfigTestSupport.bundled()
        for ((name, text) in fixtures()) upgrade(text) { run ->
            val saved = run.reload()
            val missing = bundled.getKeys(true).filter { !saved.contains(it) }
            assertTrue(missing.isEmpty(), "$name lacks keys after the upgrade: $missing")
        }
    }

    @Test
    fun everyFixtureKeepsTheValuesTheAdminSet() {
        for ((name, text) in fixtures()) upgrade(text) { run ->
            val before = YamlConfiguration().also { it.loadFromString(text) }
            val saved = run.reload()
            for (path in ConfigTestSupport.leaves(before).filter { it.substringBefore('.') !in ConfigTestSupport.MOVED_TOPS }) {
                assertEquals(before.get(path), saved.get(path), "$name changed the admin's value at $path")
            }
        }
    }

    @Test
    fun everyFixtureEndsOnTheLatestVersion() {
        for ((name, text) in fixtures()) upgrade(text) { run ->
            assertEquals(ConfigUpgrader.Outcome.UPDATED, run.result.outcome, name)
            assertEquals(ConfigTestSupport.latest(), run.reload().getInt(ConfigMigrator.VERSION_KEY), "$name version")
        }
    }

    @Test
    fun aSecondRunChangesNothing() {
        for ((name, text) in fixtures()) upgrade(text) { first ->
            val saved = first.file.readText()
            upgrade(saved) { second ->
                assertEquals(ConfigUpgrader.Outcome.UP_TO_DATE, second.result.outcome, "$name second run")
                assertEquals(saved, second.file.readText(), "$name second run rewrote the file")
                assertTrue(second.log.isEmpty(), "$name second run logged ${second.log}")
            }
        }
    }

    @Test
    fun theBackupHoldsTheOriginalFileText() {
        for ((name, text) in fixtures()) upgrade(text) { run ->
            val backup = run.result.backup ?: error("$name: no backup reported")
            assertTrue(backup.name.startsWith("config.yml.backup-v"), "$name backup name ${backup.name}")
            assertEquals(text, backup.readText(), "$name backup differs from the original")
        }
    }

    @Test
    fun movedMapAndBedrockOptionsCarryTheirValues() {
        upgrade(ConfigTestSupport.v19()) { run ->
            val saved = run.reload()
            assertEquals(false, saved.get("integrations.maps.bluemap.enabled"))
            assertEquals("Mine", saved.get("integrations.maps.bluemap.marker_set_label"))
            assertEquals(true, saved.get("integrations.maps.dynmap.enabled"))
            assertEquals(false, saved.get("integrations.bedrock.forms_enabled"))
            for (old in listOf("bluemap", "dynmap", "bedrock")) assertTrue(!saved.contains(old), "$old still there")
        }
    }

    @Test
    fun commentsOnTheIntegrationsSectionAreRestoredWhenComingFromBeforeVersion20() {
        val bundled = ConfigTestSupport.bundled()
        for ((name, text) in fixtures().filter { it.first == "ancient" || it.first == "v19" }) upgrade(text) { run ->
            val saved = run.reload()
            val bare = bundled.getKeys(true).filter { it.startsWith("integrations") && bundled.getComments(it).isNotEmpty() }
                .filter { saved.getComments(it).isEmpty() }
            assertTrue(bare.isEmpty(), "$name lost the comments of: ${bare.take(5)}")
        }
    }

    @Test
    fun theWholeChainOfMigrationsRunsOnAnAncientFileInOrder() {
        upgrade(ConfigTestSupport.ancient()) { run ->
            assertEquals(listOf(3, 20), run.result.applied)
            assertEquals(listOf("legacy"), run.reload().getStringList("skin_packs"))
        }
    }
}
