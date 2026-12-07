package dev.mizarc.waystonewarps.infrastructure.integrations

import dev.mizarc.waystonewarps.infrastructure.config.IntegrationConfigMigration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Config version 20 moves the old map and Bedrock options under `integrations:` without losing a value. */
class IntegrationConfigMigrationTest {
    /** A config as a map of dotted paths to values, with section removal like Bukkit's `set(path, null)`. */
    private class Fake(initial: Map<String, Any?>) {
        val data = LinkedHashMap<String, Any?>(initial)
        val config = IntegrationConfigMigration.Config(
            childKeys = { path ->
                data.keys.filter { it.startsWith("$path.") }.map { it.removePrefix("$path.").substringBefore('.') }.toSet()
            },
            isValueSet = { path -> data.containsKey(path) },
            get = { path -> data[path] },
            set = { path, value ->
                if (value == null) {
                    data.remove(path)
                    data.keys.removeIf { it.startsWith("$path.") }
                } else {
                    data[path] = value
                }
            }
        )
    }

    private val oldConfig = mapOf<String, Any?>(
        "update.enabled" to true,
        "bluemap.enabled" to false,
        "bluemap.marker_set_label" to "Hubs",
        "bluemap.show_access_levels" to listOf("PUBLIC"),
        "dynmap.icon" to "star",
        "squaremap.icon_size" to 32,
        "pl3xmap.hide_by_default" to true,
        "bedrock.forms_enabled" to false
    )

    @Test
    fun everyValueMovesToItsNewPathAndTheOldKeysAreGone() {
        val fake = Fake(oldConfig)
        val moved = IntegrationConfigMigration.migrate(fake.config)
        assertEquals(false, fake.data["integrations.maps.bluemap.enabled"], "a false value moves too")
        assertEquals("Hubs", fake.data["integrations.maps.bluemap.marker_set_label"])
        assertEquals(listOf("PUBLIC"), fake.data["integrations.maps.bluemap.show_access_levels"])
        assertEquals("star", fake.data["integrations.maps.dynmap.icon"])
        assertEquals(32, fake.data["integrations.maps.squaremap.icon_size"])
        assertEquals(true, fake.data["integrations.maps.pl3xmap.hide_by_default"])
        assertEquals(false, fake.data["integrations.bedrock.forms_enabled"])
        assertEquals(7, moved.size)
        assertTrue(fake.data.keys.none { it.startsWith("bluemap") || it.startsWith("dynmap") || it.startsWith("squaremap") || it.startsWith("pl3xmap") || it.startsWith("bedrock") })
    }

    @Test
    fun otherKeysAreLeftAlone() {
        val fake = Fake(oldConfig)
        IntegrationConfigMigration.migrate(fake.config)
        assertEquals(true, fake.data["update.enabled"])
    }

    @Test
    fun aValueAlreadyAtTheNewPathIsNeverOverwritten() {
        val fake = Fake(mapOf("bluemap.icon" to "old.png", "integrations.maps.bluemap.icon" to "new.png"))
        val moved = IntegrationConfigMigration.migrate(fake.config)
        assertEquals("new.png", fake.data["integrations.maps.bluemap.icon"])
        assertFalse(fake.data.containsKey("bluemap.icon"), "the old key is still removed")
        assertTrue(moved.isEmpty())
    }

    @Test
    fun runningItTwiceChangesNothingMore() {
        val fake = Fake(oldConfig)
        IntegrationConfigMigration.migrate(fake.config)
        val after = LinkedHashMap(fake.data)
        assertTrue(IntegrationConfigMigration.migrate(fake.config).isEmpty())
        assertEquals(after, fake.data)
    }

    @Test
    fun keysThisPluginDoesNotKnowMoveTooAndAnEmptyConfigIsFine() {
        val fake = Fake(mapOf("bluemap.some_future_option" to 7))
        IntegrationConfigMigration.migrate(fake.config)
        assertEquals(7, fake.data["integrations.maps.bluemap.some_future_option"])
        val empty = Fake(emptyMap())
        assertTrue(IntegrationConfigMigration.migrate(empty.config).isEmpty())
        assertTrue(empty.data.isEmpty())
    }
}
