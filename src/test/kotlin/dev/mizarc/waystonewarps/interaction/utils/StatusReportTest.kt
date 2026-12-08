package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.services.BackupStatus
import dev.mizarc.waystonewarps.application.services.StatusSnapshot
import dev.mizarc.waystonewarps.application.services.UpdateStatus
import dev.mizarc.waystonewarps.application.services.WriterStatus
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StatusReportTest {
    private val now = Instant.parse("2026-12-08T12:00:00Z")

    /** Every line comes out as `key|arg,arg`, so a test sees which message was chosen and what it was given. */
    private val echo = { key: String, args: List<String> -> key + "|" + args.joinToString(",") }

    private fun writer(
        async: Boolean = true, queued: Int = 0, batches: Long = 0, statements: Long = 0, lastBatchMillis: Long = 0,
        lastErrorAt: Long = 0, lastErrorMessage: String? = null
    ) = WriterStatus(async, queued, batches, statements, lastBatchMillis, lastErrorAt, lastErrorMessage)

    private fun status(
        writer: WriterStatus = writer(),
        usageEnabled: Boolean = true,
        backup: BackupStatus = BackupStatus(true, null, null),
        integrations: List<String> = emptyList(),
        update: UpdateStatus = UpdateStatus(true, null, false, null)
    ) = StatusSnapshot(
        now = now, databaseType = "SQLite", writer = writer, waystones = 12, discoveries = 34567, auditEntries = 8,
        trashed = 2, usageEnabled = usageEnabled, usageWarpRows = 5, usagePlayerRows = 9, usageUnsaved = 3,
        backup = backup, integrations = integrations, update = update
    )

    private fun lines(status: StatusSnapshot) = StatusReport.lines(status, echo)

    @Test
    fun aQuietServerGivesOneLinePerTopic() {
        val result = lines(status())
        assertEquals(
            listOf(
                LocalizationKeys.STATUS_DATABASE_ASYNC + "|SQLite",
                LocalizationKeys.STATUS_WRITER + "|0,0,0,0",
                LocalizationKeys.STATUS_WRITER_NO_ERROR + "|",
                LocalizationKeys.STATUS_COUNTS + "|12,34567,2,8",
                LocalizationKeys.STATUS_USAGE + "|5,9,3",
                LocalizationKeys.STATUS_BACKUP_NONE + "|",
                LocalizationKeys.STATUS_INTEGRATIONS_NONE + "|",
                LocalizationKeys.STATUS_UPDATE_NONE + "|"
            ),
            result
        )
    }

    @Test
    fun numbersArePassedAsPlainStringsWithoutSeparators() {
        val result = lines(status(writer = writer(queued = 1234567, statements = 9876543210L, batches = 1000)))
        assertTrue(result.any { it == LocalizationKeys.STATUS_WRITER + "|1234567,9876543210,1000,0" })
        assertTrue(result.any { it.endsWith("|12,34567,2,8") }, "34567 must not become 34,567")
    }

    @Test
    fun writesThatAreNotInTheBackgroundHaveNoWriterLines() {
        val result = lines(status(writer = writer(async = false)))
        assertEquals(LocalizationKeys.STATUS_DATABASE_SYNC + "|SQLite", result.first())
        assertFalse(result.any { it.startsWith(LocalizationKeys.STATUS_WRITER) })
    }

    @Test
    fun aWriteErrorShowsItsMessageAndHowLongAgo() {
        val at = now.minusSeconds(2 * 3600).toEpochMilli()
        val result = lines(status(writer = writer(lastErrorAt = at, lastErrorMessage = "disk full")))
        assertTrue(result.contains(LocalizationKeys.STATUS_WRITER_ERROR + "|disk full," + LocalizationKeys.TIME_AGO_HOURS + "|2"))
        assertFalse(result.any { it.startsWith(LocalizationKeys.STATUS_WRITER_NO_ERROR) })
    }

    @Test
    fun aLongOrMultiLineErrorMessageIsCutToOneLine() {
        val message = "first line\nsecond line " + "x".repeat(300)
        val result = lines(status(writer = writer(lastErrorAt = now.toEpochMilli(), lastErrorMessage = message)))
        val line = result.single { it.startsWith(LocalizationKeys.STATUS_WRITER_ERROR) }
        val shown = line.substringAfter("|").substringBefore("," + LocalizationKeys.TIME_AGO_NOW)
        assertFalse('\n' in shown)
        assertEquals(StatusReport.MAX_ERROR_LENGTH, shown.length)
        assertTrue(shown.endsWith("..."))
        assertTrue(shown.startsWith("first line second line"))
    }

    @Test
    fun aMissingErrorMessageStillGivesAReadableLine() {
        val result = lines(status(writer = writer(lastErrorAt = now.toEpochMilli(), lastErrorMessage = null)))
        assertTrue(result.any { it.startsWith(LocalizationKeys.STATUS_WRITER_ERROR + "|unknown,") })
    }

    @Test
    fun switchedOffUsageStatsSaySoAndShowNoNumbers() {
        val result = lines(status(usageEnabled = false))
        assertTrue(result.contains(LocalizationKeys.STATUS_USAGE_OFF + "|"))
        assertFalse(result.any { it.startsWith(LocalizationKeys.STATUS_USAGE + "|") })
    }

    @Test
    fun theBackupLineHasTheNameAndAge() {
        val backup = BackupStatus(true, "storage-2026-12-08.sqlite", now.minusSeconds(90 * 60))
        val result = lines(status(backup = backup))
        assertTrue(result.contains(LocalizationKeys.STATUS_BACKUP + "|storage-2026-12-08.sqlite," + LocalizationKeys.TIME_AGO_HOURS + "|1"))
    }

    @Test
    fun aDatabaseWithoutBackupsIsNotReportedAsHavingNone() {
        val result = lines(status(backup = BackupStatus(false, null, null)))
        assertTrue(result.contains(LocalizationKeys.STATUS_BACKUP_NOT_KEPT + "|"))
        assertFalse(result.any { it.startsWith(LocalizationKeys.STATUS_BACKUP_NONE) })
    }

    @Test
    fun integrationsAreListedInOrder() {
        val result = lines(status(integrations = listOf("BlueMap", "dynmap")))
        assertTrue(result.contains(LocalizationKeys.STATUS_INTEGRATIONS + "|BlueMap, dynmap"))
    }

    @Test
    fun theUpdateLineFollowsWhatTheCheckerKnows() {
        assertTrue(lines(status(update = UpdateStatus(false, null, false, null)))
            .contains(LocalizationKeys.STATUS_UPDATE_OFF + "|"))
        assertTrue(lines(status(update = UpdateStatus(true, "1.9.0", false, null)))
            .contains(LocalizationKeys.STATUS_UPDATE_AVAILABLE + "|1.9.0"))
        assertTrue(lines(status(update = UpdateStatus(true, "1.9.0", true, null)))
            .contains(LocalizationKeys.STATUS_UPDATE_STAGED + "|1.9.0"))
        assertTrue(lines(status(update = UpdateStatus(true, null, false, "no published release found")))
            .contains(LocalizationKeys.STATUS_UPDATE_FAILED + "|no published release found"))
    }

    @Test
    fun aNewerReleaseWinsOverAnOldFailure() {
        val result = lines(status(update = UpdateStatus(true, "1.9.0", false, "timeout")))
        assertTrue(result.contains(LocalizationKeys.STATUS_UPDATE_AVAILABLE + "|1.9.0"))
        assertFalse(result.any { it.startsWith(LocalizationKeys.STATUS_UPDATE_FAILED) })
    }
}
