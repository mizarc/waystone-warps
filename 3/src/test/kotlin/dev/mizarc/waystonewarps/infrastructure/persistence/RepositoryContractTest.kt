package dev.mizarc.waystonewarps.infrastructure.persistence

import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.trash.ArchivedCoOwner
import dev.mizarc.waystonewarps.domain.trash.ArchivedDiscovery
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageSnapshot
import IconMeta
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.warps.WarpGroup
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.infrastructure.persistence.audit.AuditLogRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.coowner.CoOwnerRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.discoveries.DiscoveryRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.groups.WarpGroupRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.notifications.DiscoveryNotificationRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.Storage
import dev.mizarc.waystonewarps.infrastructure.persistence.trash.DeletedWarpRepositorySQLite
import dev.mizarc.waystonewarps.infrastructure.persistence.usage.UsageRepositorySQLite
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
    fun warpsAreFoundByChunkIncludingNegativeCoordinates() {
        val world = UUID.randomUUID()
        val repo = warps()
        val a = warpOf(UUID.randomUUID(), world, "A", 0)
        val b = warpOf(UUID.randomUUID(), world, "B", 15)
        val c = warpOf(UUID.randomUUID(), world, "C", 16)
        val d = warpOf(UUID.randomUUID(), world, "D", -1)
        val e = warpOf(UUID.randomUUID(), world, "E", -16)
        val f = warpOf(UUID.randomUUID(), world, "F", -17)
        val elsewhere = warpOf(UUID.randomUUID(), UUID.randomUUID(), "G", 0)
        for (w in listOf(a, b, c, d, e, f, elsewhere)) repo.add(w)

        fun ids(view: WarpRepositorySQLite, x: Int, z: Int = 0) = view.getByChunk(world, x, z).map { it.id }.toSet()
        for (view in listOf(repo, warps())) {
            assertEquals(setOf(a.id, b.id), ids(view, 0))
            assertEquals(setOf(c.id), ids(view, 1))
            assertEquals(setOf(d.id, e.id), ids(view, -1))
            assertEquals(setOf(f.id), ids(view, -2))
            assertTrue(ids(view, 0, 5).isEmpty())
        }
    }

    @Test
    fun theChunkLookupFollowsMovesRemovalsAndUnsavedChanges() {
        val world = UUID.randomUUID()
        val repo = warps()
        val warp = warpOf(UUID.randomUUID(), world, "A", 1)
        repo.add(warp)
        assertEquals(listOf(warp.id), repo.getByChunk(world, 0, 0).map { it.id })

        warp.position = Position3D(40, 64, 0)
        assertTrue(repo.getByChunk(world, 0, 0).isEmpty(), "an unsaved move never shows a stale hit")
        repo.update(warp)
        assertTrue(repo.getByChunk(world, 0, 0).isEmpty())
        assertEquals(listOf(warp.id), repo.getByChunk(world, 2, 0).map { it.id })

        repo.remove(warp.id)
        assertTrue(repo.getByChunk(world, 2, 0).isEmpty())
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
    fun coOwnerPermissionsDefaultToEverythingAndSurviveAReload() {
        val warp = UUID.randomUUID(); val a = UUID.randomUUID(); val b = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.grant(warp, a); repo.grant(warp, b)
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warp, a), "a new co-owner starts with everything")
        assertEquals(127, storage.connection.getFirstRow("SELECT permissions FROM ${t.warpCoOwners} WHERE playerId = ?", a)?.getInt("permissions"))

        val some = CoOwnerPermissions.of(CoOwnerPermission.RENAME, CoOwnerPermission.SKIN)
        repo.setPermissions(warp, a, some)
        assertEquals(some, repo.permissionsOf(warp, a))
        assertTrue(repo.hasPermission(warp, a, CoOwnerPermission.SKIN))
        assertFalse(repo.hasPermission(warp, a, CoOwnerPermission.MOVE))
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warp, b), "only that co-owner changed")

        val reloaded = CoOwnerRepositorySQLite(storage)
        assertEquals(some, reloaded.permissionsOf(warp, a), "the choice reached the database")
        assertEquals(CoOwnerPermissions.ALL, reloaded.permissionsOf(warp, b))

        repo.setPermissions(warp, a, CoOwnerPermissions.NONE)
        assertEquals(CoOwnerPermissions.NONE, CoOwnerRepositorySQLite(storage).permissionsOf(warp, a), "nothing allowed is stored as 0, not as a missing value")
        assertTrue(CoOwnerRepositorySQLite(storage).isCoOwner(warp, a), "a co-owner with no permissions is still a co-owner")
    }

    @Test
    fun revokingAndAppointingAgainGivesEverythingAgain() {
        val warp = UUID.randomUUID(); val a = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.grant(warp, a)
        repo.setPermissions(warp, a, CoOwnerPermissions.NONE)
        repo.revoke(warp, a)
        assertEquals(CoOwnerPermissions.NONE, repo.permissionsOf(warp, a), "no longer a co-owner")
        repo.grant(warp, a)
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warp, a))
        assertEquals(CoOwnerPermissions.ALL, CoOwnerRepositorySQLite(storage).permissionsOf(warp, a))
    }

    @Test
    fun settingPermissionsOfSomeoneWhoIsNotACoOwnerDoesNothing() {
        val warp = UUID.randomUUID(); val stranger = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.setPermissions(warp, stranger, CoOwnerPermissions.ALL)
        assertFalse(repo.isCoOwner(warp, stranger))
        assertEquals(CoOwnerPermissions.NONE, repo.permissionsOf(warp, stranger))
        assertFalse(repo.hasPermission(warp, stranger, CoOwnerPermission.ACCESS))
        assertEquals(0, rows(t.warpCoOwners))
    }

    @Test
    fun revokeAllAlsoForgetsThePermissions() {
        val warp = UUID.randomUUID(); val a = UUID.randomUUID()
        val repo = CoOwnerRepositorySQLite(storage)
        repo.grant(warp, a)
        repo.setPermissions(warp, a, CoOwnerPermissions.of(CoOwnerPermission.MOVE))
        repo.revokeAll(warp)
        assertEquals(0, rows(t.warpCoOwners))
        repo.grant(warp, a)
        assertEquals(CoOwnerPermissions.ALL, repo.permissionsOf(warp, a))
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

    // --- Audit log -------------------------------------------------------------------------------------------

    private fun auditEntry(second: Int, action: AuditAction = AuditAction.RENAME, warp: UUID = UUID.randomUUID(),
                           owner: UUID? = UUID.randomUUID(), actor: UUID? = null) =
        AuditEntry(UUID.randomUUID(), Instant.parse("2026-01-01T00:00:00Z").plusSeconds(second.toLong()), action, warp,
            "Name \"$second\"", "world: 1, -2, 3", owner, actor, "Old -> New, \u00e9")

    @Test
    fun auditEntriesSurviveAReloadAndComeBackNewestFirst() {
        val warp = UUID.randomUUID(); val owner = UUID.randomUUID(); val actor = UUID.randomUUID()
        val first = auditEntry(1, AuditAction.CREATE, warp, owner, owner)
        val second = auditEntry(2, AuditAction.MOVE, warp, owner, actor)
        val unrelated = auditEntry(3, AuditAction.BREAK, actor = null)
        AuditLogRepositorySQLite(storage).apply { add(first); add(second); add(unrelated) }

        val reloaded = AuditLogRepositorySQLite(storage)
        assertEquals(listOf(unrelated, second, first), reloaded.recent(10))
        assertEquals(listOf(second, first), reloaded.byWarp(warp, 10))
        assertEquals(listOf(second, first), reloaded.byPlayer(owner, 10), "the owner of the waystone")
        assertEquals(listOf(second), reloaded.byPlayer(actor, 10), "the one who acted")
        assertEquals(listOf(unrelated), reloaded.recent(1), "the count limits the result")
        assertNull(reloaded.recent(10).last { it.id == unrelated.id }.actorId)
    }

    @Test
    fun auditEntriesPastTheAgeOrTheCountAreDeletedByPrune() {
        val repo = AuditLogRepositorySQLite(storage)
        (1..6).forEach { repo.add(auditEntry(it)) }

        repo.prune(Instant.parse("2026-01-01T00:00:03Z"), 0) // older than second 3: seconds 1 and 2 go
        assertEquals(4, repo.recent(10).size)
        assertEquals(4, rows(t.auditLog))

        repo.prune(null, 2) // only the newest two stay
        assertEquals(listOf("Name \"6\"", "Name \"5\""), repo.recent(10).map { it.warpName })
        assertEquals(2, rows(t.auditLog))
        assertEquals(2, AuditLogRepositorySQLite(storage).recent(10).size)
    }

    @Test
    fun theMemoryHoldsOnlyTheNewestEntriesButTheDatabaseKeepsThemAll() {
        val repo = AuditLogRepositorySQLite(storage, 3)
        (1..5).forEach { repo.add(auditEntry(it)) }
        assertEquals(listOf("Name \"5\"", "Name \"4\"", "Name \"3\""), repo.recent(10).map { it.warpName })
        assertEquals(5, rows(t.auditLog))
        assertEquals(3, AuditLogRepositorySQLite(storage, 3).recent(10).size, "a restart loads only the newest")
    }

    @Test
    fun entriesOlderThanTheMemoryWindowAreFoundInTheDatabaseNewestFirst() {
        val repo = AuditLogRepositorySQLite(storage, 3)
        val entries = (1..5).map { auditEntry(it) }
        entries.forEach { repo.add(it) }
        // The window holds entries 5, 4 and 3; entries 2 and 1 exist only in the database
        assertEquals(listOf(entries[1], entries[0]), repo.searchOlder(AuditFilter.ALL, 10))
        assertEquals(listOf(entries[1]), repo.searchOlder(AuditFilter.ALL, 1), "the count limits the result")
        assertEquals(listOf(entries[1], entries[0]), AuditLogRepositorySQLite(storage, 3).searchOlder(AuditFilter.ALL, 10),
            "after a restart with a full window")
    }

    @Test
    fun nothingIsOlderWhenTheMemoryWindowHoldsTheWholeLog() {
        val repo = AuditLogRepositorySQLite(storage, 10)
        (1..3).forEach { repo.add(auditEntry(it)) }
        assertTrue(repo.searchOlder(AuditFilter.ALL, 10).isEmpty())
    }

    @Test
    fun olderEntriesCanBeFilteredByWaystoneIdPrefixAndPlayer() {
        val warpA = UUID.randomUUID(); val warpB = UUID.randomUUID()
        val owner = UUID.randomUUID(); val actor = UUID.randomUUID()
        val repo = AuditLogRepositorySQLite(storage, 1)
        val a1 = auditEntry(1, warp = warpA, owner = owner, actor = actor)
        val b2 = auditEntry(2, warp = warpB, owner = UUID.randomUUID())
        val a3 = auditEntry(3, warp = warpA, owner = owner)
        val b4 = auditEntry(4, warp = warpB, owner = UUID.randomUUID())
        listOf(a1, b2, a3, b4).forEach { repo.add(it) } // the window holds only b4

        assertEquals(listOf(a3, a1), repo.searchOlder(AuditFilter(warpId = warpA), 10))
        assertEquals(listOf(b2), repo.searchOlder(AuditFilter(warpId = warpB), 10), "b4 is in memory and not repeated")
        assertEquals(listOf(a3, a1), repo.searchOlder(AuditFilter.byIdPrefix(warpA.toString().take(8))!!, 10))
        assertEquals(listOf(a3, a1), repo.searchOlder(AuditFilter(playerId = owner), 10), "as the owner")
        assertEquals(listOf(a1), repo.searchOlder(AuditFilter(playerId = actor), 10), "as the one who acted")
        assertEquals(listOf(a1), repo.searchOlder(AuditFilter(warpId = warpA, playerId = actor), 10), "both conditions")
    }

    @Test
    fun anEntryOfTheWindowsOldestMomentIsNotReturnedAsOlder() {
        val repo = AuditLogRepositorySQLite(storage, 2)
        val first = auditEntry(1)
        val twinA = auditEntry(2)
        val twinB = auditEntry(2) // the very same millisecond as twinA
        listOf(first, twinA, twinB).forEach { repo.add(it) } // the window holds both twins
        assertEquals(listOf(first), repo.searchOlder(AuditFilter.ALL, 10))
        assertEquals(listOf(first), repo.searchOlder(AuditFilter.ALL, 1))
    }

    @Test
    fun anIdPrefixWithAWildcardNeverReachesTheDatabase() {
        val repo = AuditLogRepositorySQLite(storage, 1)
        (1..3).forEach { repo.add(auditEntry(it)) }
        assertTrue(repo.searchOlder(AuditFilter(warpIdPrefix = "%"), 10).isEmpty())
        assertTrue(repo.searchOlder(AuditFilter(warpIdPrefix = "ab_d"), 10).isEmpty())
    }

    @Test
    fun anEntryOfANewerVersionWithAnUnknownActionIsSkippedNotFatal() {
        AuditLogRepositorySQLite(storage).add(auditEntry(1))
        storage.connection.executeUpdate(
            "INSERT INTO ${t.auditLog} (id, eventTime, action, warpId) VALUES (?, ?, ?, ?)",
            UUID.randomUUID().toString(), "0001767225700", "SOMETHING_NEW", UUID.randomUUID().toString())
        assertEquals(1, AuditLogRepositorySQLite(storage).recent(10).size)
    }

    // --- Deleted waystones (the trash) -------------------------------------------------------------------------

    private fun deleted(warp: Warp = richWarp(), second: Int = 1, by: UUID? = UUID.randomUUID(),
                        reason: DeleteReason = DeleteReason.PLAYER_BREAK) =
        DeletedWarp(
            warp, Instant.parse("2026-01-01T00:00:00Z").plusSeconds(second.toLong()), by, reason,
            listOf(ArchivedCoOwner(UUID.randomUUID(), CoOwnerPermissions.of(CoOwnerPermission.ICON, CoOwnerPermission.MOVE)),
                ArchivedCoOwner(UUID.randomUUID(), CoOwnerPermissions.NONE)),
            listOf(UUID.randomUUID(), UUID.randomUUID()),
            listOf(ArchivedDiscovery(UUID.randomUUID(), Instant.parse("2026-02-03T04:05:06.789Z"), Instant.parse("2026-02-04T00:00:00Z"), true),
                ArchivedDiscovery(UUID.randomUUID(), Instant.parse("2026-02-05T00:00:00Z"), Instant.parse("2026-02-05T00:00:00Z"), false))
        )

    @Test
    fun aDeletedWaystoneAndEverythingThatHungOnItSurvivesAReload() {
        val entry = deleted()
        DeletedWarpRepositorySQLite(storage).add(entry)

        val loaded = assertNotNull(DeletedWarpRepositorySQLite(storage).getById(entry.id))
        assertEquals(entry.warp.snapshot(), loaded.warp.snapshot())
        assertEquals(entry.deletedAt, loaded.deletedAt)
        assertEquals(entry.deletedBy, loaded.deletedBy)
        assertEquals(entry.reason, loaded.reason)
        assertEquals(entry.coOwners, loaded.coOwners)
        assertEquals(entry.whitelist, loaded.whitelist)
        assertEquals(entry.discoveries, loaded.discoveries)
    }

    @Test
    fun aDeletionByThePluginItselfHasNoDeleter() {
        val entry = deleted(simpleWarp("Quiet"), by = null, reason = DeleteReason.INACTIVE)
        DeletedWarpRepositorySQLite(storage).add(entry)
        val loaded = assertNotNull(DeletedWarpRepositorySQLite(storage).getById(entry.id))
        assertNull(loaded.deletedBy)
        assertEquals(DeleteReason.INACTIVE, loaded.reason)
    }

    @Test
    fun theTrashIsListedNewestFirstAndPerOwner() {
        val mine = UUID.randomUUID()
        val older = deleted(simpleWarp("Old").also { it.playerId = mine }, second = 1)
        val newer = deleted(simpleWarp("New", x = 5).also { it.playerId = mine }, second = 9)
        val someoneElses = deleted(simpleWarp("Other", x = 9), second = 5)
        DeletedWarpRepositorySQLite(storage).apply { add(older); add(someoneElses); add(newer) }

        val reloaded = DeletedWarpRepositorySQLite(storage)
        assertEquals(listOf(newer.id, someoneElses.id, older.id), reloaded.getAll().map { it.id })
        assertEquals(listOf(newer.id, older.id), reloaded.getByOwner(mine).map { it.id })
    }

    @Test
    fun deletingTheSameWaystoneAgainReplacesItsOldEntry() {
        val warp = simpleWarp("Twice")
        val repo = DeletedWarpRepositorySQLite(storage)
        repo.add(deleted(warp, second = 1))
        repo.add(deleted(warp, second = 2, reason = DeleteReason.ADMIN_DELETE))

        assertEquals(1, rows(t.deletedWarps))
        val loaded = assertNotNull(DeletedWarpRepositorySQLite(storage).getById(warp.id))
        assertEquals(DeleteReason.ADMIN_DELETE, loaded.reason)
    }

    @Test
    fun removingAnEntryReachesTheDatabase() {
        val entry = deleted()
        val repo = DeletedWarpRepositorySQLite(storage)
        repo.add(entry)
        repo.remove(entry.id)
        assertNull(repo.getById(entry.id))
        assertEquals(0, rows(t.deletedWarps))
    }

    @Test
    fun purgeDeletesOnlyEntriesBeforeTheCutoff() {
        val repo = DeletedWarpRepositorySQLite(storage)
        val old = deleted(simpleWarp("Old"), second = 10)
        val edge = deleted(simpleWarp("Edge", x = 1), second = 100)
        val fresh = deleted(simpleWarp("Fresh", x = 2), second = 1000)
        repo.apply { add(old); add(edge); add(fresh) }

        assertEquals(1, repo.purgeOlderThan(Instant.parse("2026-01-01T00:00:00Z").plusSeconds(100)))

        assertEquals(setOf(edge.id, fresh.id), DeletedWarpRepositorySQLite(storage).getAll().map { it.id }.toSet())
        assertEquals(2, rows(t.deletedWarps))
        assertEquals(0, repo.purgeOlderThan(Instant.EPOCH))
    }

    @Test
    fun aRowWithNoTimeOrBrokenIdsIsSkippedNotFatal() {
        DeletedWarpRepositorySQLite(storage).add(deleted(simpleWarp("Good")))
        storage.connection.executeUpdate(
            "INSERT INTO ${t.deletedWarps} (id, playerId, creationTime, worldId, positionX, positionY, positionZ, deletedAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            UUID.randomUUID().toString(), UUID.randomUUID().toString(), "2026-01-01T00:00:00Z", UUID.randomUUID().toString(), 1, 2, 3, "not a number")
        assertEquals(1, DeletedWarpRepositorySQLite(storage).getAll().size)
    }

    // --- Usage counters --------------------------------------------------------------------------------------

    @Test
    fun usageCountersSurviveAReloadWithTimesBeyondAnInt() {
        val warpId = UUID.randomUUID(); val playerId = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        repo.saveWarpUsage(warpId, UsageCount(5, 1_800_000_000_123L))
        repo.savePlayerUsage(playerId, UsageCount(9, 1_800_000_000_456L))

        val reloaded = UsageRepositorySQLite(storage)
        assertEquals(mapOf(warpId to UsageCount(5, 1_800_000_000_123L)), reloaded.loadWarpUsage())
        assertEquals(mapOf(playerId to UsageCount(9, 1_800_000_000_456L)), reloaded.loadPlayerUsage())
    }

    @Test
    fun savingUsageAgainReplacesTheRowInsteadOfAddingOne() {
        val warpId = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        repo.saveWarpUsage(warpId, UsageCount(1, 10))
        repo.saveWarpUsage(warpId, UsageCount(4, 40))
        repo.saveWarpUsage(warpId, UsageCount(4, 40)) // a repeated save counts nothing twice

        assertEquals(1, rows(t.warpUsage))
        assertEquals(UsageCount(4, 40), repo.loadWarpUsage().getValue(warpId))
    }

    @Test
    fun aUsageRowWithAnIdThatIsNotAUuidIsSkipped() {
        val good = UUID.randomUUID()
        UsageRepositorySQLite(storage).saveWarpUsage(good, UsageCount(2, 20))
        storage.connection.executeUpdate("INSERT INTO ${t.warpUsage} (warpId, teleports, lastUsed) VALUES (?, ?, ?)", "junk", 7, 70)
        assertEquals(setOf(good), UsageRepositorySQLite(storage).loadWarpUsage().keys)
    }

    @Test
    fun theStatementsForASnapshotSaveTheSameRowsAsTheDirectWrites() {
        val warpId = UUID.randomUUID(); val playerId = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        val statements = repo.statementsFor(
            UsageSnapshot(mapOf(warpId to UsageCount(3, 30)), mapOf(playerId to UsageCount(8, 80))))
        assertEquals(2, statements.size)
        for (statement in statements) storage.connection.executeUpdate(statement.sql, *statement.params)

        val reloaded = UsageRepositorySQLite(storage)
        assertEquals(UsageCount(3, 30), reloaded.loadWarpUsage().getValue(warpId))
        assertEquals(UsageCount(8, 80), reloaded.loadPlayerUsage().getValue(playerId))
    }

    @Test
    fun pairCountersSurviveAReloadWithTotalsBeyondAnInt() {
        val player = UUID.randomUUID(); val other = UUID.randomUUID(); val warp = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        repo.saveWarpPlayerUsage(player, warp, 5_000_000_000L)
        repo.saveWarpPlayerUsage(other, warp, 2)

        assertEquals(mapOf((player to warp) to 5_000_000_000L, (other to warp) to 2L),
            UsageRepositorySQLite(storage).loadWarpPlayerUsage())
    }

    @Test
    fun savingAPairAgainReplacesTheRowAndAJunkIdIsSkipped() {
        val player = UUID.randomUUID(); val warp = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        repo.saveWarpPlayerUsage(player, warp, 1)
        repo.saveWarpPlayerUsage(player, warp, 4)
        repo.saveWarpPlayerUsage(player, warp, 4) // a repeated save counts nothing twice
        storage.connection.executeUpdate(
            "INSERT INTO ${t.warpPlayerUsage} (playerId, warpId, teleports) VALUES (?, ?, ?)", "junk", warp.toString(), 7)

        assertEquals(2, rows(t.warpPlayerUsage))
        assertEquals(mapOf((player to warp) to 4L), repo.loadWarpPlayerUsage())
    }

    @Test
    fun pairStatementsOfASnapshotSaveTheSameRowsAsTheDirectWrites() {
        val player = UUID.randomUUID(); val warp = UUID.randomUUID()
        val repo = UsageRepositorySQLite(storage)
        val snapshot = UsageSnapshot(emptyMap(), emptyMap(), mapOf((player to warp) to 6L))
        assertEquals(1, snapshot.size)
        val statements = repo.statementsFor(snapshot)
        assertEquals(1, statements.size)
        for (statement in statements) storage.connection.executeUpdate(statement.sql, *statement.params)
        assertEquals(6L, repo.loadWarpPlayerUsage().getValue(player to warp))
    }

    @Test
    fun theOrphanCleanerKeepsPairCountersOfLiveAndTrashedWaystonesAndRemovesTheRest() {
        val live = savedWarp(simpleWarp("Live"))
        val trashed = simpleWarp("Trashed", x = 1)
        DeletedWarpRepositorySQLite(storage).add(deleted(trashed))
        val vanished = UUID.randomUUID()
        val player = UUID.randomUUID()
        val usage = UsageRepositorySQLite(storage)
        for (id in listOf(live.id, trashed.id, vanished)) usage.saveWarpPlayerUsage(player, id, 3)

        storage.sanitizeOrphans()

        assertEquals(setOf(player to live.id, player to trashed.id), UsageRepositorySQLite(storage).loadWarpPlayerUsage().keys)
    }

    @Test
    fun theOrphanCleanerKeepsUsageOfLiveAndTrashedWaystonesAndRemovesTheRest() {
        val live = savedWarp(simpleWarp("Live"))
        val trashed = simpleWarp("Trashed", x = 1)
        DeletedWarpRepositorySQLite(storage).add(deleted(trashed))
        val vanished = UUID.randomUUID()
        val player = UUID.randomUUID()
        val usage = UsageRepositorySQLite(storage)
        for (id in listOf(live.id, trashed.id, vanished)) usage.saveWarpUsage(id, UsageCount(3, 30))
        usage.savePlayerUsage(player, UsageCount(9, 90))

        storage.sanitizeOrphans()

        val after = UsageRepositorySQLite(storage)
        assertEquals(setOf(live.id, trashed.id), after.loadWarpUsage().keys)
        assertEquals(3, after.loadWarpUsage().getValue(trashed.id).teleports, "a restore must not lose the counter")
        assertEquals(UsageCount(9, 90), after.loadPlayerUsage().getValue(player), "player counters are never cleaned")
    }

    // --- Counts for the admin status view ----------------------------------------------------------------------

    @Test
    fun theRepositoriesCountWhatTheyHoldAlsoAfterAReload() {
        val discoveries = DiscoveryRepositorySQLite(storage)
        val warp = UUID.randomUUID(); val first = UUID.randomUUID(); val second = UUID.randomUUID()
        discoveries.add(Discovery(warp, first, Instant.now()))
        discoveries.add(Discovery(warp, second, Instant.now()))
        discoveries.add(Discovery(UUID.randomUUID(), first, Instant.now()))
        assertEquals(3, discoveries.count())
        discoveries.remove(warp, second)
        assertEquals(2, discoveries.count())
        assertEquals(2, DiscoveryRepositorySQLite(storage).count())

        val audit = AuditLogRepositorySQLite(storage)
        assertEquals(0, audit.count())
        audit.add(auditEntry(1))
        audit.add(auditEntry(2))
        assertEquals(2, audit.count())
        assertEquals(2, AuditLogRepositorySQLite(storage).count())

        val trash = DeletedWarpRepositorySQLite(storage)
        assertEquals(0, trash.count())
        val firstEntry = deleted()
        trash.add(firstEntry)
        trash.add(deleted(second = 2))
        assertEquals(2, trash.count())
        trash.remove(firstEntry.id)
        assertEquals(1, trash.count())
        assertEquals(1, DeletedWarpRepositorySQLite(storage).count())
    }
}
