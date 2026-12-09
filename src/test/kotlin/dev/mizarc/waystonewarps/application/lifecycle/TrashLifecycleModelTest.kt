package dev.mizarc.waystonewarps.application.lifecycle

import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.domain.audit.AuditAction
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import java.time.Duration
import java.util.Random
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Seeded random delete / restore / purge / transfer / cleanup runs plus the pinned decisions behind them. */
class TrashLifecycleModelTest {
    private val repeat = System.getProperty("ww.repeat")?.toIntOrNull() ?: 1
    private val paid = "ITEM|DIAMOND||5.0|"

    @Test
    fun randomOperationsKeepEveryInvariant() {
        for (seed in 1L..(30L * repeat)) {
            val w = LifeWorld(days = listOf(-1, 7, 30)[(seed % 3).toInt()])
            val rnd = Random(seed)
            val people = List(3) { UUID.randomUUID() }
            val log = ArrayList<String>()
            var next = 0
            repeat(60) { step ->
                val op = rnd.nextInt(12)
                log += "$step:$op"
                val live = w.repo.warps.values.toList()
                when (op) {
                    0, 1, 2 -> {
                        val owner = people[rnd.nextInt(3)]
                        val name = listOf("Home", "Mine", "Farm")[rnd.nextInt(3)]
                        if (w.repo.getByName(owner, name) == null) {
                            val warp = w.add(owner, name, next++, if (rnd.nextBoolean()) paid else null,
                                created = if (rnd.nextBoolean()) w.old else w.now,
                                world = if (rnd.nextInt(4) == 0) w.far else w.home)
                            w.coOwners.grant(warp.id, people[rnd.nextInt(3)])
                            w.whitelists.add(dev.mizarc.waystonewarps.domain.whitelist.Whitelist(warp.id, people[rnd.nextInt(3)]))
                        }
                    }
                    3 -> if (live.isNotEmpty()) w.delete.execute(live[rnd.nextInt(live.size)].id, w.admin)
                    4 -> if (live.isNotEmpty()) w.breakIt(live[rnd.nextInt(live.size)])
                    5 -> w.trash.entries.keys.toList().let { if (it.isNotEmpty()) w.restoreNoted(it[rnd.nextInt(it.size)]) }
                    6 -> { w.now = w.now.plus(Duration.ofDays(rnd.nextInt(20).toLong())); w.archive.purgeExpired() }
                    7 -> if (live.isNotEmpty()) w.transfer.execute(live[rnd.nextInt(live.size)].id, people[rnd.nextInt(3)], w.admin)
                    8, 9 -> w.inactiveRemove()
                    else -> { w.worlds.invalid = setOf(w.far); w.removeInvalid.execute(); w.worlds.invalid = emptySet() }
                }
                w.assertInvariants("seed=$seed steps=$log")
            }
        }
    }

    @Test
    fun aRestoredWaystoneHasItsPaidCostClearedEvenAfterTwoRounds() {
        val w = LifeWorld()
        val warp = w.add(UUID.randomUUID(), "Home", 1, paid)
        repeat(2) {
            w.delete.execute(warp.id, w.admin)
            val back = w.restoreNoted(warp.id)
            assertNull(assertIs<RestoreWarpResult.Success>(back).warp.paidCost)
        }
    }

    @Test
    fun theSkinPaymentSurvivesTheTrashAndARestore() {
        val w = LifeWorld()
        val warp = w.add(UUID.randomUUID(), "Home", 1, paid, skinPaid = "XP|||3.0|60")
        w.delete.execute(warp.id, w.admin)
        assertEquals("XP|||3.0|60", assertIs<RestoreWarpResult.Success>(w.restoreNoted(warp.id)).warp.skinPaidCost)
    }

    @Test
    fun aTakenNameGetsRestoredThenRestoredTwoAndSoOn() {
        val w = LifeWorld()
        val owner = UUID.randomUUID()
        val first = w.add(owner, "Home", 1)
        w.delete.execute(first.id, w.admin)
        w.add(owner, "Home", 2)
        w.add(owner, "Home (restored)", 3)
        val back = assertIs<RestoreWarpResult.Success>(w.restoreNoted(first.id))
        assertEquals("Home (restored 2)", back.warp.name)
        assertTrue(back.renamed)
    }

    @Test
    fun aTransferClearsPaidCostKeepsTheSkinPaymentAndBlocksADuplicateName() {
        val w = LifeWorld()
        val (a, b) = UUID.randomUUID() to UUID.randomUUID()
        val warp = w.add(a, "Home", 1, paid, skinPaid = "XP|||3.0|60")
        w.coOwners.grant(warp.id, b)
        w.add(b, "Home", 2)
        assertEquals(TransferWarpResult.NameTaken, w.transfer.execute(warp.id, b, w.admin))
        assertEquals(paid, warp.paidCost)
        warp.name = "Camp"
        assertIs<TransferWarpResult.Success>(w.transfer.execute(warp.id, b, w.admin))
        assertEquals(b, warp.playerId)
        assertNull(warp.paidCost)
        assertEquals("XP|||3.0|60", warp.skinPaidCost)
        assertTrue(w.coOwners.granted.none { it == warp.id to b })
    }

    @Test
    fun invalidWorldRemovalKeepsNothingInTheTrashAndLeavesNoRows() {
        val w = LifeWorld(days = -1)
        val warp = w.add(UUID.randomUUID(), "Gone", 1, world = w.far)
        w.coOwners.grant(warp.id, UUID.randomUUID())
        w.worlds.invalid = setOf(w.far)
        assertEquals(1 to 1, w.removeInvalid.execute())
        assertTrue(w.trash.entries.isEmpty() && w.repo.warps.isEmpty() && w.coOwners.granted.isEmpty())
        assertEquals(AuditAction.INVALID_WORLD, w.audit.records.single().action)
    }

    @Test
    fun anInactiveRemoveTrashesWithItsOwnReasonAndQueuesTheRefundForAnOfflineOwner() {
        val w = LifeWorld(days = -1)
        val owner = UUID.randomUUID()
        val warp = w.add(owner, "Old", 1, paid, created = w.old)
        w.payments.online = false
        assertEquals(1, w.inactiveRemove().removed)
        assertEquals(DeleteReason.INACTIVE, w.trash.entries.getValue(warp.id).reason)
        assertEquals(1, w.pending.waiting[owner]?.size)
        w.assertInvariants("inactive")
    }
}
