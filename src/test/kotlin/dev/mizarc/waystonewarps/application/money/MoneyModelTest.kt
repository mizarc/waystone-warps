package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.application.results.UpdateWarpSkinResult
import java.util.Random
import java.util.UUID
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Seeded random sessions of create / skin / transfer / break / offline / join. After EVERY step the books must
 * balance: charged - refunded - queued == what live waystones record as paid + what was knowingly given up.
 */
class MoneyModelTest {
    private val players = List(3) { UUID(0, it + 1L) }
    private val skinKeys = listOf("F", "M3", "M4")
    private val seeds = 40 * (System.getProperty("ww.repeat")?.toIntOrNull() ?: 1)

    private class Outcome(val charged: Double, val refunded: Double, val pending: Double, val forfeited: Double)

    private fun run(seed: Long, steps: Int = 60): Outcome {
        val rnd = Random(seed)
        val w = MoneyWorld()
        var forfeited = 0.0
        fun check(step: Int, op: String) {
            val books = w.ledger.charged - w.ledger.refunded - w.pending()
            val expected = w.held() + forfeited
            assertTrue(abs(books - expected) < 1e-6, "seed=$seed step=$step op=$op books=$books expected=$expected")
            assertTrue(w.pending() > -1e-9, "seed=$seed step=$step negative queue")
        }
        repeat(steps) { step ->
            val p = players[rnd.nextInt(players.size)]
            val warps = w.repo.warps.values.toList()
            val op = when (rnd.nextInt(8)) {
                0, 1 -> {
                    w.ledger.affordable = rnd.nextInt(5) != 0
                    val fail = rnd.nextInt(10) == 0
                    if (fail) w.repo.failOnAdd = IllegalStateException("db")
                    runCatching { w.newWarp(p) }
                    w.repo.failOnAdd = null
                    if (fail) "create-fails" else "create"
                }
                2, 3 -> {
                    if (warps.isNotEmpty()) {
                        val warp = warps[rnd.nextInt(warps.size)]
                        val free = rnd.nextInt(6) == 0
                        val before = PaidCosts.decode(warp.skinPaidCost)?.amount ?: 0.0
                        w.ledger.affordable = rnd.nextInt(5) != 0
                        val result = w.skin.execute(warp.playerId, warp.id, skinKeys[rnd.nextInt(3)], free = free)
                        if (free && result == UpdateWarpSkinResult.Success) forfeited += before
                    }
                    "skin"
                }
                4 -> {
                    if (warps.isNotEmpty()) {
                        val warp = warps[rnd.nextInt(warps.size)]
                        val extra = PaidCosts.decode(warp.paidCost)?.amount ?: 0.0
                        val to = players.first { it != warp.playerId && it != p }
                        if (w.transfer.execute(warp.id, to) is TransferWarpResult.Success) forfeited += extra
                    }
                    "transfer"
                }
                5 -> {
                    if (warps.isNotEmpty()) forfeited += w.breakWarp(warps[rnd.nextInt(warps.size)])
                    "break"
                }
                6 -> { w.ledger.offline += p; "offline" }
                else -> { w.join(p); "join" }
            }
            check(step, op)
        }
        players.forEach { w.join(it) }
        assertEquals(0.0, w.pending(), "seed=$seed queue not drained")
        assertTrue(w.ledger.refundedCosts.all { it.amount > 0.0 }, "seed=$seed empty refund")
        assertTrue(w.ledger.refunded <= w.ledger.charged + 1e-6, "seed=$seed refunded more than charged")
        return Outcome(w.ledger.charged, w.ledger.refunded, w.pending(), forfeited)
    }

    @Test
    fun booksBalanceAfterEveryStepOfRandomSessions() {
        for (seed in 1..seeds) run(seed.toLong())
    }

    @Test
    fun longSessionsKeepBalancingAndNeverRefundMoreThanWasCharged() {
        for (seed in 1000..(1000 + seeds / 4)) run(seed.toLong(), steps = 300)
    }

    @Test
    fun aSessionReplaysIdenticallyFromItsSeed() {
        val a = run(77)
        val b = run(77)
        assertEquals(listOf(a.charged, a.refunded, a.forfeited), listOf(b.charged, b.refunded, b.forfeited))
    }

    @Test
    fun aFailedCreateLeavesNoWaystoneNoDiscoveryAndNoNetCharge() {
        for (seed in 1..seeds) {
            val rnd = Random(seed.toLong())
            val w = MoneyWorld()
            val owner = players[0]
            repeat(rnd.nextInt(4)) { w.newWarp(owner) }
            val warps = w.repo.warps.size
            val discoveries = w.discoveries.discoveries.size
            val net = w.ledger.charged - w.ledger.refunded
            w.repo.failOnAdd = IllegalStateException("db")
            runCatching { w.newWarp(owner) }
            assertEquals(warps, w.repo.warps.size, "seed=$seed")
            assertEquals(discoveries, w.discoveries.discoveries.size, "seed=$seed")
            assertEquals(net, w.ledger.charged - w.ledger.refunded, 1e-9, "seed=$seed")
        }
    }

    @Test
    fun creatingNeverChargesMoreThanTheGrowingPriceAndRecordsExactlyWhatWasCharged() {
        val w = MoneyWorld()
        repeat(8) { w.newWarp(players[0]) }
        val recorded = w.repo.warps.values.mapNotNull { PaidCosts.decode(it.paidCost)?.amount }.sorted()
        assertEquals(w.ledger.chargedCosts.map { it.amount }.sorted(), recorded)
        assertEquals(listOf(5.0, 6.0, 7.0, 8.0, 9.0, 10.0, 11.0), recorded)
        assertTrue(w.newWarp(players[1]) is CreateWarpResult.Success)
    }
}
