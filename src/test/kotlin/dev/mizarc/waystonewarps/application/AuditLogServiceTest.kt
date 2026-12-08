package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.AuditLogService
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuditLogServiceTest {
    private val repo = TestAuditRepository()
    private val owner = UUID.randomUUID()
    private val actor = UUID.randomUUID()
    private val now = Instant.parse("2026-12-06T10:00:00Z")
    private var enabled = true
    private val log = AuditLogService(repo, { enabled }, { "world_nether" }, { now })
    private val warp = testWarpAt(owner, Position3D(1, 64, -3), name = WarpNames.fromTyped("&6Home"))

    @Test
    fun anEntryHoldsACopyOfTheWaystoneAsItWas() {
        log.record(AuditAction.RENAME, warp, actor, "Home -> Base")
        val entry = repo.entries.single()
        assertEquals(AuditAction.RENAME, entry.action)
        assertEquals(warp.id, entry.warpId)
        assertEquals("Home", entry.warpName, "colour codes are stripped")
        assertEquals("world_nether: 1, 64, -3", entry.location)
        assertEquals(owner, entry.ownerId)
        assertEquals(actor, entry.actorId)
        assertEquals("Home -> Base", entry.details)
        assertEquals(now, entry.time)
    }

    @Test
    fun theActorCanBeMissingWhenThePluginDidItItself() {
        log.record(AuditAction.INVALID_WORLD, warp)
        assertNull(repo.entries.single().actorId)
    }

    @Test
    fun nothingIsWrittenWhenTheLogIsOffAndTheSettingAppliesStraightAway() {
        enabled = false
        log.record(AuditAction.CREATE, warp, actor)
        assertTrue(repo.entries.isEmpty())
        enabled = true
        log.record(AuditAction.CREATE, warp, actor)
        assertEquals(1, repo.entries.size)
    }

    @Test
    fun aFailingRepositoryNeverStopsTheAction() {
        repo.failOnAdd = IllegalStateException("database is gone")
        log.record(AuditAction.BREAK, warp, actor) // must not throw
        assertTrue(repo.entries.isEmpty())
    }

    @Test
    fun entriesCanBeFoundByWaystonePlayerAndIdStartAndComeNewestFirst() {
        val other = testWarpAt(UUID.randomUUID(), Position3D(0, 0, 0))
        log.record(AuditAction.CREATE, warp, owner)
        log.record(AuditAction.CREATE, other, other.playerId)
        log.record(AuditAction.MOVE, warp, actor)
        assertEquals(listOf(AuditAction.MOVE, AuditAction.CREATE), log.byWarp(warp.id, 10).map { it.action })
        assertEquals(1, log.byPlayer(actor, 10).size, "the actor matches")
        assertEquals(2, log.byPlayer(owner, 10).size, "the owner matches too")
        assertEquals(1, log.byPlayer(other.playerId, 10).size)
        assertEquals(2, log.byWarpPrefix(warp.id.toString().take(8), 10).size)
        assertEquals(1, log.byWarp(warp.id, 1).size, "the count limits the result")
        assertTrue(log.byWarpPrefix("", 10).isEmpty())
    }

    private fun entryOf(second: Int, warpId: UUID = warp.id, ownerId: UUID? = owner, actorId: UUID? = null) =
        AuditEntry(UUID.randomUUID(), now.plusSeconds(second.toLong()), AuditAction.RENAME, warpId, "Home", "w: 0, 0, 0", ownerId, actorId, "")

    @Test
    fun aSearchFiltersTheEntriesInMemoryNewestFirst() {
        val other = UUID.randomUUID()
        val a = entryOf(1); val b = entryOf(2, warpId = other, ownerId = UUID.randomUUID()); val c = entryOf(3)
        repo.entries += listOf(a, b, c)
        assertEquals(listOf(c, a), log.search(AuditFilter(warpId = warp.id), 10))
        assertEquals(listOf(c), log.search(AuditFilter(warpId = warp.id), 1))
        assertEquals(listOf(c, b, a), log.search(AuditFilter.ALL, 10))
        assertTrue(log.search(AuditFilter.ALL, 0).isEmpty())
    }

    @Test
    fun anOlderSearchIsPassedToTheRepository() {
        val old = entryOf(1)
        repo.older = listOf(old)
        assertEquals(listOf(old), log.searchOlder(AuditFilter(playerId = owner), 5))
        assertTrue(log.searchOlder(AuditFilter(playerId = actor), 5).isEmpty())
    }
}
