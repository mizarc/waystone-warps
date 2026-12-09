package dev.mizarc.waystonewarps.infrastructure.services.runners

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.services.InactiveCleanupRunner
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The thread hops, the failure stages and the log lines of the inactive-owner scan, with a runner that queues tasks. */
class InactiveCleanupRunnerTest {
    private val fx = CleanupFixture()
    private val runner = RecordingRunner()
    private val log = LogCapture()
    private val config = InactiveConfig()
    private val activity = RecordingActivity(runner, fx.longAgo)

    private fun runnerFor(fixture: CleanupFixture = fx, activity: RecordingActivity = this.activity) =
        InactiveCleanupRunner(runner, fixture.cleanup, activity, config, log.logger)

    private class Answer {
        var found: List<InactiveWarps.Inactive>? = null
        var thread = ""
    }

    private fun scan(r: InactiveCleanupRunner = runnerFor()): Answer = Answer().also { a ->
        r.scan(30) { a.found = it; a.thread = runner.current }
    }

    @Test
    fun scanQueuesOnlyOneGlobalTaskAtFirst() {
        fx.addWarp()
        scan()
        assertEquals(listOf("global"), runner.queued)
        assertTrue(activity.calls.isEmpty(), "nothing is read before the global task runs")
    }

    @Test
    fun scanReadsOnGlobalLooksUpPeopleOnAsyncAndAnswersOnGlobal() {
        val warp = fx.addWarp()
        val answer = scan()
        runner.runAll()
        assertEquals(listOf("global", "async", "global"), runner.ran)
        assertEquals(listOf(fx.owner to "async"), activity.calls)
        assertEquals("global", answer.thread)
        assertEquals(listOf(warp.id), answer.found!!.map { it.warp.id })
    }

    @Test
    fun onlyWaystonesThatWereQuietThemselvesHavePeopleLookedUp() {
        val busyOwner = UUID.randomUUID()
        val busy = fx.addWarp(by = busyOwner)
        fx.discoveries.add(Discovery(busy.id, busyOwner, fx.longAgo, Instant.parse("2999-01-01T00:00:00Z"), false))
        fx.addWarp()
        scan()
        runner.runAll()
        assertEquals(setOf(fx.owner), activity.calls.map { it.first }.toSet())
    }

    @Test
    fun aFailingSnapshotLogsOneWarningAndStopsTheChain() {
        val broken = CleanupFixture { inner ->
            object : CoOwnerRepository by inner { override fun coOwnersOf(warpId: UUID): List<UUID> = throw IllegalStateException("db gone") }
        }
        broken.addWarp()
        val answer = scan(runnerFor(broken))
        runner.runAll()
        assertEquals(listOf("global"), runner.ran)
        assertEquals(1, log.warnings.size)
        assertTrue("db gone" in log.warnings[0])
        assertEquals(null, answer.found)
    }

    @Test
    fun aFailingLastSeenLookupLogsOneWarningAndNeverAnswers() {
        fx.addWarp()
        activity.failure = IllegalStateException("no player data")
        val answer = scan()
        runner.runAll()
        assertEquals(listOf("global", "async"), runner.ran)
        assertEquals(1, log.warnings.size)
        assertEquals(null, answer.found)
    }

    @Test
    fun aCallbackThatThrowsIsLoggedOnceAndDoesNotEscape() {
        fx.addWarp()
        runnerFor().scan(30) { throw IllegalStateException("menu closed") }
        runner.runAll()
        assertEquals(listOf("global", "async", "global"), runner.ran)
        assertEquals(1, log.warnings.size)
    }

    @Test
    fun runConfiguredDoesNothingWhenInactiveOwnerDaysIsZero() {
        fx.addWarp()
        config.days = 0
        runnerFor().runConfigured()
        assertTrue(runner.queued.isEmpty())
    }

    @Test
    fun flagModeSaysHowManyAreNew() {
        fx.addWarp()
        runnerFor().runConfigured()
        runner.runAll()
        assertTrue(log.infos.single { "no activity" in it }.contains("(1 new)"), log.infos.toString())
    }

    @Test
    fun globalModeMakesTheWaystoneGlobalAndSaysSo() {
        val warp = fx.addWarp()
        config.action = InactiveAction.GLOBAL
        runnerFor().runConfigured()
        runner.runAll()
        assertEquals(WarpAccess.GLOBAL, warp.accessLevel)
        assertTrue(log.infos.any { it.startsWith("Made 1 inactive waystone(s) global") }, log.infos.toString())
    }

    @Test
    fun removeModeSaysTheyAreInTheTrashWhenTheTrashIsOn() {
        fx.addWarp()
        config.action = InactiveAction.REMOVE
        config.softDays = 180
        runnerFor().runConfigured()
        runner.runAll()
        assertEquals(0, fx.repo.getAll().size)
        assertTrue(log.infos.single { it.startsWith("Removed 1") }.endsWith("They are in the trash."), log.infos.toString())
    }

    @Test
    fun removeModeSaysNothingAboutTheTrashWhenItIsOff() {
        fx.addWarp()
        config.action = InactiveAction.REMOVE
        config.softDays = 0
        runnerFor().runConfigured()
        runner.runAll()
        assertTrue(log.infos.single { it.startsWith("Removed 1") }.endsWith("days)."), log.infos.toString())
    }

    @Test
    fun anOwnerWhoIsBackIsSkippedAndTheLogSaysSo() {
        val warp = fx.addWarp()
        fx.online += fx.owner
        config.action = InactiveAction.GLOBAL
        runnerFor().runConfigured()
        runner.runAll()
        assertEquals(WarpAccess.PRIVATE, warp.accessLevel)
        assertTrue(log.infos.any { it.startsWith("Skipped 1") }, log.infos.toString())
    }

    @Test
    fun nothingInactiveLogsNothing() {
        fx.addWarp()
        activity.answer = fx.now
        runnerFor().runConfigured()
        runner.runAll()
        assertTrue(log.records.isEmpty(), log.records.toString())
    }
}
