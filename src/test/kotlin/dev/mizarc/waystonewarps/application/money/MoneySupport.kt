package dev.mizarc.waystonewarps.application.money

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestConfig
import dev.mizarc.waystonewarps.application.TestCoOwners
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestPendingRefunds
import dev.mizarc.waystonewarps.application.TestWarpRepository
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.cost.CalculateExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.actions.management.UpdateWarpSkin
import dev.mizarc.waystonewarps.application.actions.world.CreateWarp
import dev.mizarc.waystonewarps.application.results.CreateWarpResult
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.SkinCatalogSource
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.skins.Skin
import dev.mizarc.waystonewarps.domain.skins.SkinCatalog
import dev.mizarc.waystonewarps.domain.skins.SkinCost
import dev.mizarc.waystonewarps.domain.skins.SkinCostType
import dev.mizarc.waystonewarps.domain.skins.SkinPack
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID

/** A payment fake that keeps running totals of what was charged and refunded, so a test can check the books. */
class LedgerPayments : PaymentService {
    var affordable = true
    val offline = mutableSetOf<UUID>()
    var charged = 0.0
    var refunded = 0.0
    val chargedCosts = mutableListOf<PaymentCost>()
    val refundedCosts = mutableListOf<PaymentCost>()
    val refundedTo = mutableListOf<UUID>()
    val pointsCharged = mutableListOf<Int>()
    override fun canAfford(playerId: UUID, cost: PaymentCost) = affordable
    override fun charge(playerId: UUID, cost: PaymentCost): Boolean {
        if (!affordable) return false
        charged += cost.amount
        chargedCosts += cost
        return true
    }
    override fun canAffordXpPoints(playerId: UUID, points: Int) = affordable
    override fun chargeXpPoints(playerId: UUID, points: Int): Boolean {
        if (!affordable) return false
        pointsCharged += points
        return true
    }
    override fun isOnline(playerId: UUID) = playerId !in offline
    override fun refund(playerId: UUID, cost: PaymentCost) {
        refunded += cost.amount
        refundedCosts += cost
        refundedTo += playerId
    }
    override fun xpPointsForLevels(playerId: UUID, levels: Int) = levels * 10
    override fun formatMoney(amount: Double) = amount.toString()
}

/** A [WarpRepository] whose saves of an existing waystone fail, to test the undo paths. */
class FailingUpdateRepo(private val inner: TestWarpRepository) : WarpRepository by inner {
    override fun update(warp: Warp) { throw IllegalStateException("disk full") }
}

fun skinOf(key: String, cost: SkinCost) = Skin(key, "p", null, List(5) { key }, key, cost)
fun moneySkin(key: String, price: Double) = skinOf(key, SkinCost(SkinCostType.MONEY, null, price))
fun catalogOf(vararg skins: Skin) = SkinCatalog(listOf(SkinPack("p", "p", "", "STONE", skins.toList())))

/**
 * Real create / skin / transfer / refund actions wired to fakes. Extra waystones cost MONEY: the first is free
 * (limit 1), then 5, 6, 7 ... Skins: F is free, M3 costs 3 and M4 costs 4.
 */
class MoneyWorld(
    skins: SkinCatalog = catalogOf(skinOf("F", SkinCost.FREE), moneySkin("M3", 3.0), moneySkin("M4", 4.0)),
    base: SkinCatalog = skins
) {
    val worldId: UUID = UUID.randomUUID()
    val repo = TestWarpRepository()
    val discoveries = TestDiscoveries()
    val effects = TestWorldEffects()
    val config = TestConfig().apply { extraCostType = CostType.MONEY; extraCostStart = 5.0; extraCostIncrease = 1.0; extraCostScaleEvery = 1 }
    val attributes = TestAttributes(warpLimit = 1)
    val ledger = LedgerPayments()
    val queue = TestPendingRefunds()
    val source = object : SkinCatalogSource {
        override val catalog = skins
        override val baseCatalog = base
    }
    val create = CreateWarp(repo, effects, discoveries, effects, effects, effects,
        CalculateExtraWarpCost(repo, attributes, config), ledger, { "F" })
    val skin = UpdateWarpSkin(repo, effects, source, ledger, effects, queue)
    val transfer = TransferWarp(repo, TestCoOwners(), discoveries, effects)
    val refund = RefundExtraWarpCost(ledger, config, queue)
    private var counter = 0

    fun newWarp(owner: UUID, creative: Boolean = false): CreateWarpResult {
        counter++
        return create.execute(owner, "W$counter", Position3D(counter, 64, 0), worldId, "F", creative = creative)
    }
    fun created(owner: UUID): Warp = (newWarp(owner) as CreateWarpResult.Success).warp

    /** What the live waystones say was paid (extra cost plus skin cost). */
    fun held(): Double = repo.warps.values.sumOf {
        (PaidCosts.decode(it.paidCost)?.amount ?: 0.0) + (PaidCosts.decode(it.skinPaidCost)?.amount ?: 0.0)
    }
    fun pending(): Double = queue.waiting.values.sumOf { list -> list.sumOf { it.amount } }
    /** Like the destruction listener: refund the extra cost, drop the waystone. Returns the money that is kept. */
    fun breakWarp(warp: Warp): Double {
        val skinHeld = PaidCosts.decode(warp.skinPaidCost)?.amount ?: 0.0
        val extraHeld = PaidCosts.decode(warp.paidCost)?.amount ?: 0.0
        refund.execute(warp.playerId, warp)
        repo.remove(warp.id)
        return skinHeld + if (config.extraCostRefund) 0.0 else extraHeld
    }
    /** Like the join listener: pay out whatever was queued for [playerId]. */
    fun join(playerId: UUID) {
        ledger.offline.remove(playerId)
        queue.take(playerId).forEach { ledger.refund(playerId, it) }
    }
}
