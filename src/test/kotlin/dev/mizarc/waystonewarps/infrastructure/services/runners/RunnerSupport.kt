package dev.mizarc.waystonewarps.infrastructure.services.runners

import IconMeta
import dev.mizarc.waystonewarps.application.TestAuditLog
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDeletedWarps
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestNotifications
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestPendingRefunds
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWhitelists
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.InactiveWarpCleanup
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.PlayerActivity
import dev.mizarc.waystonewarps.application.services.WarpArchive
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.inactive.InactiveAction
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.TaskRunner
import java.time.Instant
import java.util.UUID
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/** A [TaskRunner] that queues tasks and runs them in order on demand, remembering which thread each one asked for. */
class RecordingRunner : TaskRunner {
    private val queue = ArrayDeque<Pair<String, () -> Unit>>()
    val ran = ArrayList<String>()
    var current = ""

    override fun runGlobal(task: () -> Unit) { queue.addLast("global" to task) }
    override fun runAsync(task: () -> Unit) { queue.addLast("async" to task) }

    val queued: List<String> get() = queue.map { it.first }

    fun runAll() {
        while (queue.isNotEmpty()) {
            val (label, task) = queue.removeFirst()
            current = label
            ran += label
            task()
        }
        current = ""
    }
}

/** A logger that keeps what it is given, without touching the console. */
class LogCapture {
    val records = ArrayList<Pair<Level, String>>()
    val logger: Logger = Logger.getAnonymousLogger().apply {
        useParentHandlers = false
        level = Level.ALL
        addHandler(object : Handler() {
            override fun publish(record: LogRecord) { records += record.level to record.message }
            override fun flush() {}
            override fun close() {}
        })
    }
    val warnings: List<String> get() = records.filter { it.first == Level.WARNING }.map { it.second }
    val infos: List<String> get() = records.filter { it.first == Level.INFO }.map { it.second }
}

/** The settings the runner reads; everything else is the plain [TestConfig]. */
class InactiveConfig(var days: Int = 30, var action: InactiveAction = InactiveAction.FLAG, var softDays: Int = 0) : ConfigService by TestConfig() {
    override fun getInactiveOwnerDays() = days
    override fun getInactiveOwnerAction() = action
    override fun getSoftDeleteDays() = softDays
}

/** A [PlayerActivity] that says when everyone was last seen and records on which thread it was asked. */
class RecordingActivity(private val runner: RecordingRunner, var answer: Instant?) : PlayerActivity {
    val calls = ArrayList<Pair<UUID, String>>()
    var failure: RuntimeException? = null

    override fun lastSeen(playerId: UUID): Instant? {
        calls += playerId to runner.current
        failure?.let { throw it }
        return answer
    }
}

/** The real [InactiveWarpCleanup] on the test fakes, wired as InactiveWarpCleanupTest does; dates are fixed, not read from a clock. */
class CleanupFixture(wrapCoOwners: (TestCoOwners) -> CoOwnerRepository = { it }) {
    val longAgo: Instant = Instant.parse("2000-01-01T00:00:00Z")
    val now: Instant = Instant.parse("2026-06-01T00:00:00Z")
    val owner: UUID = UUID.randomUUID()
    val world: UUID = UUID.randomUUID()
    val repo = TestWarpRepository()
    val discoveries = TestDiscoveries()
    val online = HashSet<UUID>()
    private val coOwners = TestCoOwners()
    private val effects = TestWorldEffects()
    private val audit = TestAuditLog()
    private val archive = WarpArchive(TestDeletedWarps(), coOwners, TestWhitelists(), discoveries, { 180 }, { now })
    private val delete = DeleteWarp(repo, effects, discoveries, TestWhitelists(), effects, effects, effects, coOwners, TestNotifications(), audit, archive)
    private val refund = RefundExtraWarpCost(TestPayments().also { it.online = false }, TestConfig(), TestPendingRefunds())
    val cleanup = InactiveWarpCleanup(repo, wrapCoOwners(coOwners), discoveries, delete, refund, effects, effects, audit,
        isOnline = { it in online }, exempt = { emptySet() }, maxRemovals = { 0 }, clock = { now })

    private var next = 0

    fun addWarp(access: WarpAccess = WarpAccess.PRIVATE, by: UUID = owner): Warp =
        Warp(UUID.randomUUID(), by, longAgo, "W${next}", world, Position3D(next++, 64, 0), "LODESTONE", IconMeta(), "LODESTONE", access)
            .also { repo.add(it) }
}
