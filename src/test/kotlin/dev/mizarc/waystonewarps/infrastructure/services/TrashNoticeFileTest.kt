package dev.mizarc.waystonewarps.infrastructure.services

import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrashNoticeFileTest {
    private val dir = Files.createTempDirectory("trash-notice").toFile()

    @Test
    fun aMissingFileMeansNeverIgnored() {
        assertNull(TrashNoticeFile(File(dir, "none.properties")).ignoredAt())
    }

    @Test
    fun theMomentSurvivesANewInstance() {
        val file = File(dir, "notice.properties")
        val time = Instant.parse("2026-12-06T10:15:30.123Z")
        TrashNoticeFile(file).saveIgnoredAt(time)
        assertEquals(time, TrashNoticeFile(file).ignoredAt())
    }

    @Test
    fun savingAgainReplacesTheMoment() {
        val file = File(dir, "again.properties")
        val store = TrashNoticeFile(file)
        store.saveIgnoredAt(Instant.parse("2026-12-06T10:00:00Z"))
        store.saveIgnoredAt(Instant.parse("2026-12-07T10:00:00Z"))
        assertEquals(Instant.parse("2026-12-07T10:00:00Z"), store.ignoredAt())
    }

    @Test
    fun aDamagedFileReadsAsNeverIgnored() {
        val file = File(dir, "bad.properties")
        file.writeText("ignored_at=not a number\n")
        assertNull(TrashNoticeFile(file).ignoredAt())
    }
}
