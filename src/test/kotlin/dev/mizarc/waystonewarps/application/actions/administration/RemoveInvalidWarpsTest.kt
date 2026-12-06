package dev.mizarc.waystonewarps.application.actions.administration

import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.TestWorlds
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cleaning up waystones of deleted worlds is destructive, so it must only ever touch the invalid ones. */
class RemoveInvalidWarpsTest {
    private val gone = UUID.randomUUID()
    private val alive = UUID.randomUUID()
    private val player = UUID.randomUUID()
    private val repo = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val whitelists = TestWhitelists()
    private val coOwners = TestCoOwners()
    private val notifications = TestNotifications()
    private val effects = TestWorldEffects()
    private val worlds = TestWorlds(invalid = setOf(gone))
    private val orphan = testWarpAt(player, Position3D(0, 0, 0), gone).also { repo.add(it) }
    private val healthy = testWarpAt(player, Position3D(5, 5, 5), alive).also { repo.add(it) }

    init {
        for (w in listOf(orphan, healthy)) {
            discoveries.add(Discovery(w.id, player, Instant.now()))
            whitelists.add(Whitelist(w.id, player))
            coOwners.grant(w.id, player)
            notifications.setEnabled(w.id, player, true)
        }
    }

    @Test
    fun removeAllDeletesOnlyWaystonesInInvalidWorlds() {
        val (removed, checked) = RemoveAllInvalidWarps(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute()
        assertEquals(1 to 2, removed to checked)
        assertNull(repo.getById(orphan.id))
        assertNotNull(repo.getById(healthy.id))
        assertTrue(discoveries.getByWarp(orphan.id).isEmpty() && whitelists.getByWarp(orphan.id).isEmpty())
        assertEquals(1, discoveries.getByWarp(healthy.id).size)
        assertEquals(listOf(player), whitelists.getByWarp(healthy.id))
        assertEquals(orphan, effects.lastDeleted)
    }

    @Test
    fun coOwnersAndNotificationSettingsGoWithTheRemovedWaystones() {
        RemoveAllInvalidWarps(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute()
        assertTrue(coOwners.coOwnersOf(orphan.id).isEmpty())
        assertTrue(!notifications.isEnabledFor(orphan.id, player))
        assertEquals(listOf(player), coOwners.coOwnersOf(healthy.id), "healthy waystones keep their co-owners")
        assertTrue(notifications.isEnabledFor(healthy.id, player))

        RemoveInvalidWarpsForWorld(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute(alive)
        assertEquals(listOf(player), coOwners.coOwnersOf(healthy.id))
    }

    @Test
    fun removeForWorldAlsoClearsCoOwnersAndNotifications() {
        RemoveInvalidWarpsForWorld(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute(gone)
        assertTrue(coOwners.coOwnersOf(orphan.id).isEmpty())
        assertTrue(!notifications.isEnabledFor(orphan.id, player))
        assertEquals(listOf(orphan.id), notifications.clearedWarps)
    }

    @Test
    fun removeForWorldOnlyLooksAtThatWorld() {
        assertEquals(0 to 1, RemoveInvalidWarpsForWorld(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute(alive))
        assertNotNull(repo.getById(healthy.id))
        assertNotNull(repo.getById(orphan.id), "an invalid world other than the one asked about is left alone")
        assertEquals(1 to 1, RemoveInvalidWarpsForWorld(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute(gone))
        assertNull(repo.getById(orphan.id))
    }

    @Test
    fun nothingInvalidMeansNothingHappens() {
        worlds.invalid = emptySet()
        assertEquals(0 to 2, RemoveAllInvalidWarps(repo, worlds, discoveries, whitelists, coOwners, notifications, effects).execute())
        assertEquals(2, repo.getAll().size)
        assertTrue(effects.calls.isEmpty())
    }
}
