package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import IconMeta
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.infrastructure.persistence.coowner.CoOwnerRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.groups.WarpGroupRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.notifications.DiscoveryNotificationRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.warps.WarpRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.whitelist.WhitelistRepositorySQLite
import java.time.Instant
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What every database backend must do for the six repositories. The repositories keep everything in memory and read the
 * database only when they are created, so "a restart" in these tests is simply creating a new repository on the same
 * storage: if it sees the data, the data really reached the database.
 */
abstract class RepositoryContractTest {
    protected lateinit var storage: Storage
    protected abstract fun createStorage(): Storage
    protected open fun closeStorage() {}

    @BeforeTest fun openStorage() { storage = createStorage() }
    @AfterTest fun closeIt() { closeStorage() }

    private val t get() = storage.connection.tables
    protected fun rows(table: String): Int = storage.connection.getFirstRow("SELECT COUNT(*) AS n FROM $table")?.getInt("n") ?: -1
    protected fun warps() = WarpRepositorySQLite(storage)
    protected fun savedWarp(warp: Warp = simpleWarp()): Warp = warp.also { warps().add(it) }

    // --- Waystones -------------------------------------------------------------------------------------------

    @Test
    fun everyWarpFieldSurvivesAReload() {
        val original = richWarp()
        warps().add(original)
        val loaded = assertNotNull(warps().getById(original.id))
        assertEquals(original.snapshot(), loaded.snapshot())
    }

    @Test
    fun emptyOptionalFieldsComeBackEmpty() {
        val original = simpleWarp()
        warps().add(original)
        val loaded = assertNotNull(warps().getById(original.id))
        assertNull(loaded.groupId)
        assertNull(loaded.paidCost)
        assertNull(loaded.skinPaidCost)
        assertEquals(IconMeta(), loaded.iconMeta)
    }

    @Test
    fun updatedWarpIsSaved() {
        val repo = warps()
        val warp = richWarp()
        repo.add(warp)
        warp.name = "Renamed"
        warp.block = "DEEPSLATE"
        warp.accessLevel = WarpAccess.PRIVATE
        warp.position = Position3D(1, 2, 3)
        warp.icon = "EMERALD"
        warp.iconMeta = IconMeta(strings = listOf("changed"))
        warp.groupId = null
        warp.paidCost = null
        warp.skinPaidCost = "ITEM|OAK_LOG||3.0|"
        repo.update(warp)
        assertEquals(warp.snapshot(), assertNotNull(warps().getById(warp.id)).snapshot())
    }

    @Test
    fun removedWarpIsGoneFromTheDatabase() {
        val keep = savedWarp()
        val gone = savedWarp(simpleWarp("gone", x = 5))
        warps().remove(gone.id)
        assertEquals(1, rows(t.warps))
        val reloaded = warps()
        assertNull(reloaded.getById(gone.id))
        assertNotNull(reloaded.getById(keep.id))
    }

    @Test
    fun positionLookupWorksAfterAReload() {
        val warp = savedWarp(simpleWarp(x = 40))
        assertEquals(warp.id, warps().getByPosition(Position3D(40, 64, 0), warp.worldId)?.id)
        assertNull(warps().getByPosition(Position3D(41, 64, 0), warp.worldId))
    }

    @Test
    fun unreadableIconMetaAndUnknownAccessLevelLoadWithDefaults() {
        val damaged = savedWarp(richWarp())
        val fine = savedWarp(richWarp())
        storage.connection.executeUpdate(
            "UPDATE ${t.warps} SET iconMeta=?, accessLevel=? WHERE id=?", "{not json", "FROM_THE_FUTURE", damaged.id)
        val reloaded = warps()
        val loadedDamaged = assertNotNull(reloaded.getById(damaged.id))
        assertEquals(IconMeta(), loadedDamaged.iconMeta)
        assertEquals(WarpAccess.PUBLIC, loadedDamaged.accessLevel)
        assertEquals(loadedDamaged.name, damaged.name)
        assertEquals(fine.snapshot(), assertNotNull(reloaded.getById(fine.id)).snapshot())
    }

    private fun warpOf(owner: UUID, world: UUID, name: String, x: Int) =
        Warp(UUID.randomUUID(), owner, Instant.now(), name, world, Position3D(x, 64, 0), "LODESTONE", IconMeta(), "STONE", WarpAccess.PUBLIC, null)

    @Test
    fun warpsCanBeFoundByPlayerWorldAndNameAfterAReload() {
        val alice = UUID.randomUUID(); val bob = UUID.randomUUID()
        val overworld = UUID.randomUUID(); val nether = UUID.randomUUID()
        val aliceHome = savedWarp(warpOf(alice, overworld, "Home", 1))
        val aliceFarm = savedWarp(warpOf(alice, nether, "Farm", 2))
        val bobHome = savedWarp(warpOf(bob, overworld, "home", 3))

        val reloaded = warps()
        assertEquals(3, reloaded.getAll().size)
        assertEquals(setOf(aliceHome.id, aliceFarm.id), reloaded.getByPlayer(alice).map { it.id }.toSet())
        assertEquals(setOf(aliceHome.id, bobHome.id), reloaded.getByWorld(overworld).map { it.id }.toSet())
        assertEquals(aliceHome.id, reloaded.getByName(alice, "HOME")?.id, "names match without regard to case")
        assertEquals(bobHome.id, reloaded.getByName(bob, "home")?.id, "and only among that player's waystones")
        assertNull(reloaded.getByName(alice, "Farmhouse"))
    }

    @Test
    fun lookupsFollowAWarpThatIsChangedAndSaved() {
        val alice = UUID.randomUUID(); val bob = UUID.randomUUID()
        val overworld = UUID.randomUUID(); val nether = UUID.randomUUID()
        val repo = warps()
        val warp = warpOf(alice, overworld, "Home", 1)
        repo.add(warp)
        val other = warpOf(alice, overworld, "Farm", 2)
        repo.add(other)

        warp.playerId = bob
        warp.name = "Base"
        warp.worldId = nether
        warp.accessLevel = WarpAccess.GLOBAL
        repo.update(warp)

        assertEquals(listOf(other.id), repo.getByPlayer(alice).map { it.id })
        assertEquals(listOf(warp.id), repo.getByPlayer(bob).map { it.id })
        assertEquals(listOf(other.id), repo.getByWorld(overworld).map { it.id })
        assertEquals(listOf(warp.id), repo.getByWorld(nether).map { it.id })
        assertNull(repo.getByName(alice, "Home"))
        assertEquals(warp.id, repo.getByName(bob, "BASE")?.id)
        assertEquals(listOf(warp.id), repo.getByAccessLevel(WarpAccess.GLOBAL).map { it.id })
        assertEquals(listOf(other.id), repo.getByAccessLevel(WarpAccess.PUBLIC).map { it.id })
        assertEquals(setOf(warp.id, other.id), repo.getAll().map { it.id }.toSet(), "the full list is not left stale")
    }

    @Test
    fun aRemovedWarpDisappearsFromEveryLookup() {
        val alice = UUID.randomUUID(); val world = UUID.randomUUID()
        val repo = warps()
        val warp = warpOf(alice, world, "Home", 1)
        repo.add(warp)
        assertEquals(1, repo.getAll().size)
        repo.remove(warp.id)
        assertTrue(repo.getByPlayer(alice).isEmpty())
        assertTrue(repo.getByWorld(world).isEmpty())
        assertNull(repo.getByName(alice, "Home"))
        assertTrue(repo.getByAccessLevel(WarpAccess.PUBLIC).isEmpty())
        assertTrue(repo.getAll().isEmpty(), "the full list is not left stale")
    }

    @Test
    fun aMovedWarpFreesItsOldBlockAfterAReload() {
        val repo = warps()
        val warp = simpleWarp(x = 10).also { repo.add(it) }
        val oldPosition = warp.position
        val newPosition = Position3D(500, 70, -3)

        warp.position = newPosition // callers change the waystone in place, then save it
        repo.update(warp)

        for (view in listOf(repo, warps())) {
            assertEquals(warp.id, view.getByPosition(newPosition, warp.worldId)?.id)
            assertNull(view.getByPosition(oldPosition, warp.worldId), "the old block still points at the waystone")
        }
    }

    @Test
    fun damagedLinksAndNotificationModesLoadAsEmptyInsteadOfBlockingStartup() {
        val warp = savedWarp(simpleWarp(groupId = UUID.randomUUID()))
        val player = UUID.randomUUID()
        storage.connection.executeUpdate("UPDATE ${t.warps} SET groupId=? WHERE id=?", "not-a-uuid", warp.id)
        storage.connection.executeUpdate(
            "INSERT INTO ${t.notificationModes} (playerId, mode) VALUES (?, ?)", player.toString(), "SHOUTING")

        val loaded = assertNotNull(warps().getById(warp.id))
        assertNull(loaded.groupId)
        assertEquals(warp.name, loaded.name)
        assertEquals(NotificationMode.DEFAULT, DiscoveryNotificationRepositorySQLite(storage).getMode(player))
    }

    // --- Discoveries -----------------------------------------------------------------------------------------

    @Test
    fun discoveriesAreListedPerWarpAndPerPlayerAfterAReload() {
        val first = UUID.randomUUID(); val second = UUID.randomUUID()
        val alice = UUID.randomUUID(); val bob = UUID.randomUUID()
        val repo = DiscoveryRepositorySQLite(storage)
        repo.add(Discovery(first, alice, Instant.now()))
        repo.add(Discovery(second, alice, Instant.now()))
        repo.add(Discovery(first, bob, Instant.now()))

        val reloaded = DiscoveryRepositorySQLite(storage)
        assertEquals(setOf(first, second), reloaded.getByPlayer(alice).map { it.warpId }.toSet())
        assertEquals(setOf(alice, bob), reloaded.getByWarp(first).map { it.playerId }.toSet())
        assertTrue(reloaded.getByPlayer(UUID.randomUUID()).isEmpty())
    }

    @Test
    fun whoDiscoveredAWarpFollowsAddsAndRemoves() {
        val warp = UUID.randomUUID(); val other = UUID.randomUUID()
        val alice = UUID.randomUUID(); val bob = UUID.randomUUID()
        val repo = DiscoveryRepositorySQLite(storage)
        repo.add(Discovery(warp, alice, Instant.now()))
        repo.add(Discovery(warp, bob, Instant.now()))
        repo.add(Discovery(other, alice, Instant.now()))
        assertEquals(setOf(alice, bob), repo.getByWarp(warp).map { it.playerId }.toSet())
        repo.remove(warp, alice)
        assertEquals(setOf(bob), repo.getByWarp(warp).map { it.playerId }.toSet())
        assertEquals(setOf(alice), repo.getByWarp(other).map { it.playerId }.toSet())
        repo.remove(warp, bob)
        assertTrue(repo.getByWarp(warp).isEmpty())
        assertTrue(repo.getByWarp(UUID.randomUUID()).isEmpty())
    }

    @Test
    fun aDiscoveryRowWithBrokenValuesIsSkippedAndTheRestStillLoad() {
        val player = UUID.randomUUID()
        val good = UUID.randomUUID(); val noTimes = UUID.randomUUID(); val badTime = UUID.randomUUID()
        DiscoveryRepositorySQLite(storage).add(Discovery(good, player, Instant.now()))
        val insert = "INSERT INTO ${t.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)"
        val now = Instant.now().toString()
        storage.connection.executeUpdate(insert, noTimes.toString(), player.toString(), null, null, 0)
        storage.connection.executeUpdate(insert, badTime.toString(), player.toString(), now, "yesterday", 0)
        storage.connection.executeUpdate(insert, "not-a-uuid", player.toString(), now, now, 0)
        assertEquals(4, rows(t.discoveries), "setup: all four rows were inserted")

        val reloaded = DiscoveryRepositorySQLite(storage)

        assertEquals(setOf(good), reloaded.getByPlayer(player).map { it.warpId }.toSet())
    }

    @Test
    fun aDiscoveryWithNoFavouriteFlagLoadsAsNotAFavourite() {
        val player = UUID.randomUUID(); val warp = UUID.randomUUID()
        val now = Instant.now().toString()
        storage.connection.executeUpdate(
            "INSERT INTO ${t.discoveries} (warpId, playerId, discoveredTime, lastVisitedTime, isFavourite) VALUES (?, ?, ?, ?, ?)",
            warp.toString(), player.toString(), now, now, null)
        assertEquals(1, rows(t.discoveries), "setup: the row was inserted")

        val loaded = assertNotNull(DiscoveryRepositorySQLite(storage).getByWarpAndPlayer(warp, player))

        assertFalse(loaded.isFavourite)
    }

    @Test
    fun discoveryRoundTripsAndDuplicateIsIgnored() {
        val warpId = UUID.randomUUID()
        val player = UUID.randomUUID()
        val found = Instant.parse("2026-01-02T03:04:05Z")
        val repo = DiscoveryRepositorySQLite(storage)
        val discovery = Discovery(warpId, player, found)
        repo.add(discovery)
        repo.add(Discovery(warpId, player, Instant.parse("2026-02-02T00:00:00Z")))
        assertEquals(1, rows(t.discoveries))

        discovery.lastVisitedTime = Instant.parse("2026-05-06T07:08:09Z")
        discovery.isFavourite = true
        repo.update(discovery)
        val back = assertNotNull(DiscoveryRepositorySQLite(storage).getByWarpAndPlayer(warpId, player))
        assertEquals(found, back.discoveredTime)
        assertEquals(Instant.parse("2026-05-06T07:08:09Z"), back.lastVisitedTime)
        assertTrue(back.isFavourite)

        repo.remove(warpId, player)
        assertEquals(0, rows(t.discoveries))
        assertNull(DiscoveryRepositorySQLite(storage).getByWarpAndPlayer(warpId, player))
    }

    // --- Whitelist, co-owners, notifications -----------------------------------------------------------------

    @Test
    fun whereAPlayerIsWhitelistedFollowsAddsAndRemoves() {
        val first = UUID.randomUUID(); val second = UUID.randomUUID(); val player = UUID.randomUUID()
        val repo = WhitelistRepositorySQLite(storage)
        repo.add(Whitelist(first, player))
        repo.add(Whitelist(second, player))
        assertEquals(setOf(first, second), repo.getByPlayer(player).toSet())
        repo.remove(first, player)
        assertEquals(setOf(second), repo.getByPlayer(player).toSet())
        repo.add(Whitelist(first, player))
        repo.removeByWarp(second)
        assertEquals(setOf(first), repo.getByPlayer(player).toSet())
        assertEquals(setOf(first), WhitelistRepositorySQLite(storage).getByPlayer(player).toSet())
        assertTrue(repo.getByPlayer(UUID.randomUUID()).isEmpty())
    }

    @Test
    fun whitelistRoundTrips() {
        val warp = UUID.randomUUID(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        val repo = WhitelistRepositorySQLite(storage)
        repo.add(Whitelist(warp, a))
        repo.add(Whitelist(warp, b))
        assertEquals(setOf(a, b), WhitelistRepositorySQLite(storage).getByWarp(warp).toSet())
        repo.remove(warp, a)
        val afterRemove = WhitelistRepositorySQLite(storage)
        assertFalse(afterRemove.isWhitelisted(warp, a))
        assertTrue(afterRemove.isWhitelisted(warp, b))
        repo.removeByWarp(warp)
        assertEquals(0, rows(t.whitelist))
        assertTrue(WhitelistRepositorySQLite(storage).getByWarp(warp).isEmpty())
    }

    @Test
    fun coOwnersRoundTrip() {
        val warp = UUID.randomUUID(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.grant(warp, a)
        repo.grant(warp, a) // granting twice must not fail or duplicate
        repo.grant(warp, b)
        assertEquals(2, rows(t.warpCoOwners))
        val reloaded = CoOwnerRepositorySQLite(storage)
        assertTrue(reloaded.isCoOwner(warp, a))
        assertEquals(listOf(warp), reloaded.warpsCoOwnedBy(a))
        repo.revoke(warp, a)
        assertFalse(CoOwnerRepositorySQLite(storage).isCoOwner(warp, a))
        repo.revokeAll(warp)
        assertEquals(0, rows(t.warpCoOwners))
    }

    @Test
    fun coOwnerLookupsAgreeAfterGrantsAndRevokes() {
        val first = UUID.randomUUID(); val second = UUID.randomUUID(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.grant(first, a); repo.grant(first, b); repo.grant(second, a)
        assertEquals(setOf(a, b), repo.coOwnersOf(first).toSet())
        assertEquals(setOf(first, second), repo.warpsCoOwnedBy(a).toSet())
        repo.revoke(first, a)
        assertFalse(repo.isCoOwner(first, a))
        assertEquals(listOf(second), repo.warpsCoOwnedBy(a))
        repo.revokeAll(first)
        assertTrue(repo.coOwnersOf(first).isEmpty())
        assertTrue(repo.warpsCoOwnedBy(b).isEmpty())
        assertTrue(repo.isCoOwner(second, a))
    }

    @Test
    fun notificationSettingsRoundTrip() {
        val warp = UUID.randomUUID(); val player = UUID.randomUUID()
        val repo = DiscoveryNotificationRepositorySQLite(storage)
        repo.setEnabled(warp, player, true)
        assertTrue(DiscoveryNotificationRepositorySQLite(storage).isEnabledFor(warp, player))
        repo.setEnabled(warp, player, false)
        assertFalse(DiscoveryNotificationRepositorySQLite(storage).isEnabledFor(warp, player))

        repo.setMode(player, NotificationMode.CHAT)
        repo.setMode(player, NotificationMode.NONE) // replaces the first row
        assertEquals(1, rows(t.notificationModes))
        assertEquals(NotificationMode.NONE, DiscoveryNotificationRepositorySQLite(storage).getMode(player))

        repo.setEnabled(warp, player, true)
        repo.clearWarp(warp)
        assertEquals(0, rows(t.notificationWarps))
    }

    // --- Groups ----------------------------------------------------------------------------------------------

    @Test
    fun groupRoundTrips() {
        val group = WarpGroup(UUID.randomUUID(), UUID.randomUUID(), "Spawn \"hub\"", "BOOKSHELF", IconMeta(strings = listOf("a, b")))
        val repo = WarpGroupRepositorySQLite(storage)
        repo.add(group)
        val back = assertNotNull(WarpGroupRepositorySQLite(storage).getById(group.id))
        assertEquals(listOf(group.createdBy, group.name, group.icon, group.iconMeta),
            listOf(back.createdBy, back.name, back.icon, back.iconMeta))

        group.name = "Renamed"
        group.icon = null
        group.iconMeta = IconMeta()
        repo.update(group)
        val updated = assertNotNull(WarpGroupRepositorySQLite(storage).getById(group.id))
        assertEquals(listOf("Renamed", null, IconMeta()), listOf(updated.name, updated.icon, updated.iconMeta))

        repo.remove(group.id)
        assertEquals(0, rows(t.warpGroups))
    }

    // --- Cleanup after deletes -------------------------------------------------------------------------------

    @Test
    fun orphanCleanupRemovesOnlyRowsOfDeletedWarps() {
        val group = WarpGroup(UUID.randomUUID(), UUID.randomUUID(), "g")
        WarpGroupRepositorySQLite(storage).add(group)
        val deleted = savedWarp(simpleWarp("deleted", x = 1))
        val kept = savedWarp(simpleWarp("kept", x = 2))
        val danglingGroup = savedWarp(simpleWarp("dangling group", groupId = UUID.randomUUID(), x = 3))
        val inGroup = savedWarp(simpleWarp("in group", groupId = group.id, x = 4))
        val player = UUID.randomUUID()
        for (warp in listOf(deleted, kept)) {
            DiscoveryRepositorySQLite(storage).add(Discovery(warp.id, player, Instant.now()))
            WhitelistRepositorySQLite(storage).add(Whitelist(warp.id, player))
            CoOwnerRepositorySQLite(storage).grant(warp.id, player)
            DiscoveryNotificationRepositorySQLite(storage).setEnabled(warp.id, player, true)
        }

        warps().remove(deleted.id)
        storage.sanitizeOrphans()

        assertEquals(1, rows(t.discoveries))
        assertEquals(1, rows(t.whitelist))
        assertEquals(1, rows(t.warpCoOwners))
        assertEquals(1, rows(t.notificationWarps))
        assertTrue(DiscoveryRepositorySQLite(storage).getByWarp(deleted.id).isEmpty())
        assertEquals(1, DiscoveryRepositorySQLite(storage).getByWarp(kept.id).size)
        assertTrue(WhitelistRepositorySQLite(storage).isWhitelisted(kept.id, player))
        assertTrue(CoOwnerRepositorySQLite(storage).isCoOwner(kept.id, player))
        assertTrue(DiscoveryNotificationRepositorySQLite(storage).isEnabledFor(kept.id, player))

        val reloaded = warps()
        assertNull(reloaded.getById(danglingGroup.id)?.groupId, "a link to a missing group is cleared")
        assertEquals(group.id, reloaded.getById(inGroup.id)?.groupId, "a link to an existing group stays")
    }

    @Test
    fun orphanCleanupDoesNothingWhenThereAreNoWarpsAtAll() {
        DiscoveryRepositorySQLite(storage).add(Discovery(UUID.randomUUID(), UUID.randomUUID(), Instant.now()))
        storage.sanitizeOrphans()
        assertEquals(1, rows(t.discoveries))
    }
}
