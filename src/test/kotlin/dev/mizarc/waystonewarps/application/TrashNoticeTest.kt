package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.services.TrashNotice
import dev.mizarc.waystonewarps.application.services.TrashNoticeStore
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrashNoticeTest {
    private class MemoryStore : TrashNoticeStore {
        var time: Instant? = null
        var failToSave = false
        override fun ignoredAt() = time
        override fun saveIgnoredAt(time: Instant) {
            if (failToSave) throw java.io.IOException("disk full")
            this.time = time
        }
    }

    private val trash = TestDeletedWarps()
    private val store = MemoryStore()
    private var enabled = true
    private var now = Instant.parse("2026-12-06T10:00:00Z")
    private val notice = TrashNotice(trash, store, { enabled }, { now })
    private val owner = UUID.randomUUID()
    private var next = 0

    private fun deleteOne(at: Instant) {
        next++
        val warp = testWarpAt(owner, Position3D(next, 64, next), UUID.randomUUID(), "W$next")
        trash.add(DeletedWarp(warp, at, null, DeleteReason.ADMIN_DELETE))
    }

    @Test
    fun anEmptyTrashPrintsNothing() {
        assertTrue(notice.startupLines().isEmpty())
    }

    @Test
    fun waystonesInTheTrashAreReportedWithTheCountAndTheCommands() {
        deleteOne(now.minusSeconds(100))
        deleteOne(now.minusSeconds(50))
        val lines = notice.startupLines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("2 "))
        assertTrue(lines.any { it.contains("/ww waystones trash ignore") })
        assertTrue(lines.any { it.contains("trash_startup_notice") })
    }

    @Test
    fun theConfigOptionTurnsTheMessageOff() {
        deleteOne(now.minusSeconds(100))
        enabled = false
        assertTrue(notice.startupLines().isEmpty())
        enabled = true
        assertEquals(3, notice.startupLines().size)
    }

    @Test
    fun ignoringHidesTheCurrentListAndReturnsHowManyWereThere() {
        deleteOne(now.minusSeconds(100))
        deleteOne(now.minusSeconds(50))
        assertEquals(2, notice.ignore())
        assertTrue(notice.startupLines().isEmpty())
        assertTrue(notice.pending().isEmpty())
    }

    @Test
    fun onlyWaystonesDeletedAfterTheIgnoreBringTheMessageBack() {
        deleteOne(now.minusSeconds(100))
        notice.ignore()
        now = now.plusSeconds(3600)
        assertTrue(notice.startupLines().isEmpty())

        deleteOne(now.minusSeconds(10))
        val lines = notice.startupLines()
        assertTrue(lines[0].startsWith("1 "), "only the new one is counted: ${lines[0]}")
        assertEquals(1, notice.pending().size)
    }

    @Test
    fun ignoringTwiceIsHarmless() {
        deleteOne(now.minusSeconds(100))
        assertEquals(1, notice.ignore())
        assertEquals(0, notice.ignore())
        assertTrue(notice.startupLines().isEmpty())
    }

    @Test
    fun aFailureToSaveTheChoiceIsReportedAndTheMessageKeepsComing() {
        deleteOne(now.minusSeconds(100))
        store.failToSave = true
        assertNull(notice.ignore())
        assertEquals(3, notice.startupLines().size)
    }

    @Test
    fun aRestoredOrPurgedWaystoneStopsCounting() {
        deleteOne(now.minusSeconds(100))
        deleteOne(now.minusSeconds(50))
        trash.entries.keys.first().let { trash.remove(it) }
        assertTrue(notice.startupLines()[0].startsWith("1 "))
    }
}
