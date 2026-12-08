package dev.mizarc.waystonewarps.infrastructure.services

import dev.mizarc.waystonewarps.application.TestAuditRepository
import dev.mizarc.waystonewarps.application.TestDeletedWarps
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.services.BackupStatus
import dev.mizarc.waystonewarps.application.services.UpdateStatus
import dev.mizarc.waystonewarps.application.services.UsageStats
import dev.mizarc.waystonewarps.application.services.UsageStatsService
import dev.mizarc.waystonewarps.application.services.WriterStatus
import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.usage.UsageCount
import dev.mizarc.waystonewarps.domain.usage.UsageRepository
import java.time.Instant
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerStatusServiceTest {
    private class StoredUsage : UsageRepository {
        val warps = LinkedHashMap<UUID, UsageCount>()
        val players = LinkedHashMap<UUID, UsageCount>()
        override fun loadWarpUsage(): Map<UUID, UsageCount> = warps.toMap()
        override fun loadPlayerUsage(): Map<UUID, UsageCount> = players.toMap()
        override fun saveWarpUsage(warpId: UUID, usage: UsageCount) { warps[warpId] = usage }
        override fun savePlayerUsage(playerId: UUID, usage: UsageCount) { players[playerId] = usage }
    }

    private val quiet: Logger = Logger.getLogger("ServerStatusServiceTest").also { it.useParentHandlers = false; it.level = Level.OFF }
    private val now = Instant.parse("2026-12-08T12:00:00Z")
    private val owner = UUID.randomUUID()

    private val warps = TestWarpRepository()
    private val discoveries = TestDiscoveries()
    private val audit = TestAuditRepository()
    private val trash = TestDeletedWarps()
    private val stored = StoredUsage()

    private var writerStatus = WriterStatus(true, 4, 10, 200, 7, 0, null)
    private var backup = BackupStatus(true, "b.sqlite", now.minusSeconds(60))
    private var integrations = listOf("BlueMap")
    private var update = UpdateStatus(true, null, false, null)
    private var calls = 0

    private fun service(usage: UsageStats = UsageStatsService(stored, true, quiet)): ServerStatusService =
        ServerStatusService(
            databaseType = "SQLite", warps = warps, discoveries = discoveries, audit = audit, trash = trash,
            usage = usage,
            writer = { calls++; writerStatus }, backup = { backup }, integrations = { integrations }, update = { update },
            clock = { now }
        )

    @Test
    fun theCountsComeFromTheRepositories() {
        val a = testWarp(owner); val b = testWarp(owner)
        warps.add(a); warps.add(b)
        discoveries.add(Discovery(a.id, owner, now))
        discoveries.add(Discovery(b.id, owner, now))
        discoveries.add(Discovery(a.id, UUID.randomUUID(), now))
        audit.add(AuditEntry(UUID.randomUUID(), now, AuditAction.RENAME, a.id, "A", "w: 0, 0, 0", owner, owner, ""))
        trash.add(DeletedWarp(testWarp(owner), now, null, DeleteReason.ADMIN_DELETE))

        val snapshot = service().snapshot()

        assertEquals(now, snapshot.now)
        assertEquals("SQLite", snapshot.databaseType)
        assertEquals(2, snapshot.waystones)
        assertEquals(3, snapshot.discoveries)
        assertEquals(1, snapshot.auditEntries)
        assertEquals(1, snapshot.trashed)
    }

    @Test
    fun theUsageNumbersCountRowsAndWhatIsNotSavedYet() {
        stored.warps[UUID.randomUUID()] = UsageCount(5, 100)
        stored.players[owner] = UsageCount(9, 100)
        val usage = UsageStatsService(stored, true, quiet)
        val service = service(usage)

        var snapshot = service.snapshot()
        assertTrue(snapshot.usageEnabled)
        assertEquals(1, snapshot.usageWarpRows)
        assertEquals(1, snapshot.usagePlayerRows)
        assertEquals(0, snapshot.usageUnsaved)

        usage.record(UUID.randomUUID(), owner, now)
        snapshot = service.snapshot()
        assertEquals(2, snapshot.usageWarpRows, "the waystone counted for the first time has a counter now")
        assertEquals(1, snapshot.usagePlayerRows)
        assertEquals(3, snapshot.usageUnsaved, "one waystone, one player and one player-at-waystone counter changed")

        usage.flush()
        assertEquals(0, service.snapshot().usageUnsaved)
    }

    @Test
    fun switchedOffUsageStatsShowZeros() {
        stored.warps[UUID.randomUUID()] = UsageCount(5, 100)
        val snapshot = service(UsageStatsService(stored, false, quiet)).snapshot()
        assertFalse(snapshot.usageEnabled)
        assertEquals(0, snapshot.usageWarpRows)
        assertEquals(0, snapshot.usagePlayerRows)
        assertEquals(0, snapshot.usageUnsaved)
    }

    @Test
    fun theLambdasAreAskedAgainOnEverySnapshot() {
        val service = service()
        assertEquals(listOf("BlueMap"), service.snapshot().integrations)
        assertEquals(4, service.snapshot().writer.queued)

        integrations = listOf("BlueMap", "dynmap")
        writerStatus = WriterStatus(true, 0, 11, 205, 3, 1_000, "oops")
        backup = BackupStatus(true, "c.sqlite", now)
        update = UpdateStatus(true, "1.9.1", true, null)
        val snapshot = service.snapshot()

        assertEquals(listOf("BlueMap", "dynmap"), snapshot.integrations)
        assertEquals(0, snapshot.writer.queued)
        assertEquals("oops", snapshot.writer.lastErrorMessage)
        assertEquals("c.sqlite", snapshot.backup.name)
        assertEquals("1.9.1", snapshot.update.availableVersion)
        assertEquals(3, calls)
    }

    @Test
    fun anEmptyServerGivesZeros() {
        val snapshot = service().snapshot()
        assertEquals(0, snapshot.waystones)
        assertEquals(0, snapshot.discoveries)
        assertEquals(0, snapshot.auditEntries)
        assertEquals(0, snapshot.trashed)
    }
}
