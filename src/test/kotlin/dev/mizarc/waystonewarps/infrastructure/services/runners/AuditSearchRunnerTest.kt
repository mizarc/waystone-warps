package dev.mizarc.waystonewarps.infrastructure.services.runners

import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.infrastructure.services.AuditSearchRunner
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Older audit entries are read on an async thread and handed back on the global thread; a database failure gives null. */
class AuditSearchRunnerTest {
    private val runner = RecordingRunner()
    private val log = LogCapture()

    private inner class StubAudit : AuditLog by TestAuditLog() {
        var result: List<AuditEntry> = emptyList()
        var failure: RuntimeException? = null
        var filter: AuditFilter? = null
        var count = -1
        var thread = ""
        override fun searchOlder(filter: AuditFilter, count: Int): List<AuditEntry> {
            this.filter = filter
            this.count = count
            thread = runner.current
            failure?.let { throw it }
            return result
        }
    }

    private val audit = StubAudit()
    private val older = AuditSearchRunner(runner, audit, log.logger)
    private val entry = AuditEntry(UUID.randomUUID(), Instant.EPOCH, AuditAction.entries.first(), UUID.randomUUID(), "W", "0,0,0", null, null, "")

    private fun ask(filter: AuditFilter = AuditFilter(), limit: Int = 10): Pair<List<List<AuditEntry>?>, MutableList<String>> {
        val answers = ArrayList<List<AuditEntry>?>()
        val threads = ArrayList<String>()
        older.older(filter, limit) { answers += it; threads += runner.current }
        runner.runAll()
        return answers to threads
    }

    @Test
    fun theFirstTaskQueuedIsAnAsyncOne() {
        older.older(AuditFilter(), 5) { }
        assertEquals(listOf("async"), runner.queued)
    }

    @Test
    fun theDatabaseIsReadOnAsyncAndTheAnswerComesBackOnGlobal() {
        audit.result = listOf(entry)
        val (answers, threads) = ask()
        assertEquals(listOf("async", "global"), runner.ran)
        assertEquals("async", audit.thread)
        assertEquals(listOf("global"), threads)
        assertEquals(listOf(listOf(entry)), answers)
    }

    @Test
    fun theFilterAndTheLimitAreHandedOnUnchanged() {
        val filter = AuditFilter(warpIdPrefix = "ab12")
        ask(filter, 7)
        assertEquals(filter, audit.filter)
        assertEquals(7, audit.count)
    }

    @Test
    fun noOlderEntriesIsAnEmptyListNotNull() {
        assertEquals(listOf(emptyList<AuditEntry>()), ask().first)
    }

    @Test
    fun aDatabaseFailureGivesNullAndOneWarning() {
        audit.failure = IllegalStateException("locked")
        val (answers, _) = ask()
        assertNull(answers.single())
        assertEquals(1, log.warnings.size)
    }

    @Test
    fun aCallbackThatThrowsIsLoggedAndDoesNotEscape() {
        older.older(AuditFilter(), 5) { throw IllegalStateException("menu closed") }
        runner.runAll()
        assertEquals(1, log.warnings.size)
    }
}
