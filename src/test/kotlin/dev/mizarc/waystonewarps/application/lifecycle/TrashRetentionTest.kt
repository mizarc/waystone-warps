package dev.mizarc.waystonewarps.application.lifecycle

import dev.mizarc.waystonewarps.application.services.TrashNotice
import dev.mizarc.waystonewarps.application.services.TrashNoticeStore
import dev.mizarc.waystonewarps.infrastructure.persistence.JdbcTestStorage
import dev.mizarc.waystonewarps.infrastructure.persistence.quietLogger
import dev.mizarc.waystonewarps.infrastructure.persistence.storage.OrphanCleaner
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How long the trash keeps things, when its console notice shows, and which database rows survive the cleaner. */
class TrashRetentionTest {
    private class MemoryStore(var ignored: Instant? = null, var failSave: Boolean = false) : TrashNoticeStore {
        override fun ignoredAt(): Instant? = ignored
        override fun saveIgnoredAt(time: Instant) {
            if (failSave) throw IllegalStateException("disk full")
            ignored = time
        }
    }

    private fun trashed(w: LifeWorld, count: Int, ageDays: Long = 0): List<UUID> {
        val ids = (1..count).map { w.add(UUID.randomUUID(), "w$it", it).id }
        w.now = w.now.minus(Duration.ofDays(ageDays))
        ids.forEach { w.delete.execute(it, w.admin) }
        w.now = w.now.plus(Duration.ofDays(ageDays))
        return ids
    }

    @Test
    fun minusOneNeverPurgesEvenAfterTenYears() {
        val w = LifeWorld(days = -1)
        trashed(w, 3)
        w.now = w.now.plus(Duration.ofDays(3650))
        assertEquals(0, w.archive.purgeExpired())
        assertEquals(3, w.trash.entries.size)
    }

    @Test
    fun zeroDeletesWithoutKeepingAnythingAndNeverPurges() {
        val w = LifeWorld(days = 0)
        val warp = w.add(UUID.randomUUID(), "Home", 1)
        assertNotNull(w.delete.execute(warp.id, w.admin))
        assertTrue(w.repo.warps.isEmpty() && w.trash.entries.isEmpty())
        assertEquals(0, w.archive.purgeExpired())
    }

    @Test
    fun aPositiveNumberPurgesOnlyEntriesOlderThanThatManyDays() {
        val w = LifeWorld(days = 7)
        val ages = listOf(6L, 7L, 8L, 30L)
        val ids = ages.map { age -> trashed(w, 1, age).single().also { w.repo.warps.clear() } }
        assertEquals(2, w.archive.purgeExpired())
        assertEquals(setOf(ids[0], ids[1]), w.trash.entries.keys)
    }

    @Test
    fun theRetentionIsReadOnEveryCallSoAReloadCountsAtOnce() {
        val w = LifeWorld(days = -1)
        trashed(w, 2, ageDays = 40)
        assertEquals(0, w.archive.purgeExpired())
        w.days = 30
        assertEquals(2, w.archive.purgeExpired())
    }

    @Test
    fun theNoticeIsEmptyWhenTheTrashIsEmptyOrSwitchedOff() {
        val w = LifeWorld()
        assertTrue(TrashNotice(w.trash, MemoryStore(), { true }, { w.now }).startupLines().isEmpty())
        trashed(w, 1)
        assertTrue(TrashNotice(w.trash, MemoryStore(), { false }, { w.now }).startupLines().isEmpty())
    }

    @Test
    fun theNoticeCountsEntriesAndIsConsoleTextWithNoPlayerPart() {
        val w = LifeWorld()
        trashed(w, 2)
        val lines = TrashNotice(w.trash, MemoryStore(), { true }, { w.now }).startupLines()
        assertTrue(lines.first().startsWith("2 deleted waystone"))
        assertTrue(lines.any { "/ww waystones trash ignore" in it })
    }

    @Test
    fun ignoreOnlyHidesTodaysEntriesAndAFutureDeletionPromptsAgain() {
        val w = LifeWorld()
        val store = MemoryStore()
        val notice = TrashNotice(w.trash, store, { true }, { w.now })
        trashed(w, 2)
        assertEquals(2, notice.ignore())
        assertTrue(notice.startupLines().isEmpty())
        w.now = w.now.plusSeconds(60)
        val late = w.add(UUID.randomUUID(), "late", 99)
        w.delete.execute(late.id, w.admin)
        assertTrue(notice.startupLines().first().startsWith("1 deleted waystone"))
    }

    @Test
    fun anIgnoreThatCannotBeSavedReturnsNullAndKeepsEverythingPending() {
        val w = LifeWorld()
        trashed(w, 2)
        val notice = TrashNotice(w.trash, MemoryStore(failSave = true), { true }, { w.now })
        assertNull(notice.ignore())
        assertEquals(2, notice.pending().size)
    }

    private fun seedRows(s: JdbcTestStorage, live: UUID, trashedId: UUID, gone: UUID) {
        val db = s.connection
        val t = db.tables
        db.executeUpdate("INSERT INTO ${t.warps} (id, playerId, creationTime, worldId, positionX, positionY, positionZ, groupId) " +
            "VALUES (?, ?, ?, ?, 1, 64, 1, ?)", live.toString(), UUID.randomUUID().toString(), "2026-01-01T00:00:00Z",
            UUID.randomUUID().toString(), UUID.randomUUID().toString())
        db.executeUpdate("INSERT INTO ${t.deletedWarps} (id, playerId, creationTime, worldId, positionX, positionY, positionZ, deletedAt) " +
            "VALUES (?, ?, ?, ?, 2, 64, 2, ?)", trashedId.toString(), UUID.randomUUID().toString(), "2026-01-01T00:00:00Z",
            UUID.randomUUID().toString(), "1780000000")
        for (id in listOf(live, trashedId, gone)) {
            val p = UUID.randomUUID().toString()
            db.executeUpdate("INSERT INTO ${t.discoveries} (warpId, playerId) VALUES (?, ?)", id.toString(), p)
            db.executeUpdate("INSERT INTO ${t.whitelist} (warpId, playerId, creationTime) VALUES (?, ?, ?)", id.toString(), p, "x")
            db.executeUpdate("INSERT INTO ${t.warpCoOwners} (warpId, playerId) VALUES (?, ?)", id.toString(), p)
            db.executeUpdate("INSERT INTO ${t.notificationWarps} (warpId, playerId) VALUES (?, ?)", id.toString(), p)
            db.executeUpdate("INSERT INTO ${t.warpUsage} (warpId) VALUES (?)", id.toString())
            db.executeUpdate("INSERT INTO ${t.warpPlayerUsage} (playerId, warpId) VALUES (?, ?)", p, id.toString())
        }
    }

    private fun rows(s: JdbcTestStorage, table: String): Int =
        s.connection.getFirstRow("SELECT COUNT(*) AS n FROM $table;")?.getInt("n") ?: -1

    @Test
    fun theOrphanCleanerKeepsListsOfLiveWaystonesAndCountersOfLiveAndTrashedOnes() {
        JdbcTestStorage().use { s ->
            seedRows(s, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())
            OrphanCleaner.run(s.connection, quietLogger)
            val t = s.connection.tables
            for (table in listOf(t.discoveries, t.whitelist, t.warpCoOwners, t.notificationWarps)) assertEquals(1, rows(s, table), table)
            for (table in listOf(t.warpUsage, t.warpPlayerUsage)) assertEquals(2, rows(s, table), table)
            val group = s.connection.getFirstRow("SELECT groupId FROM ${t.warps};")?.getString("groupId")
            assertNull(group)
        }
    }

    @Test
    fun anEmptyWaystoneTableMeansTheCleanerDeletesNothing() {
        JdbcTestStorage().use { s ->
            val t = s.connection.tables
            s.connection.executeUpdate("INSERT INTO ${t.discoveries} (warpId, playerId) VALUES (?, ?)", "a", "b")
            OrphanCleaner.run(s.connection, quietLogger)
            assertEquals(1, rows(s, t.discoveries))
        }
    }
}
