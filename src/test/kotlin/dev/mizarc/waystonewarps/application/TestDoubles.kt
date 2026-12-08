package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.ExtraCostScaleMode
import dev.mizarc.waystonewarps.application.services.HologramService
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.PendingRefunds
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.StructureBuilderService
import dev.mizarc.waystonewarps.application.services.StructureParticleService
import dev.mizarc.waystonewarps.application.services.TeleportCostSettings
import dev.mizarc.waystonewarps.application.services.WarpEventPublisher
import dev.mizarc.waystonewarps.domain.discoveries.Discovery
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID

/**
 * Small in-memory stand-ins for the services the actions talk to, shared by the action tests. They record what was
 * done to them so a test can say exactly what must (and must not) have happened.
 */

/** Settings with plain defaults; a test changes only the ones it cares about. */
class TestConfig : ConfigService {
    var totalCap = -1
    var extraCostType = CostType.ITEM
    var extraCostItem = "DIAMOND"
    var extraCostItemModel = ""
    var extraCostStart = 1.0
    var extraCostIncrease = 0.0
    var extraCostScaleEvery = 0
    var extraCostScaleMode = ExtraCostScaleMode.ADDITIVE
    var extraCostRefund = true

    override fun getPluginLanguage() = "en"
    override fun getWarpLimit() = 1
    override fun getTeleportTimer() = 0
    override fun getTeleportCooldown() = 0
    override fun getTeleportCostSettings(worldName: String?) =
        TeleportCostSettings(false, CostType.ITEM, "ENDER_PEARL", "", 1.0, false, 1, 1, 100.0)
    override fun isTeleportCostDimensionScaling() = false
    override fun getTeleportCostNetherMultiplier() = 8.0
    override fun getTeleportCostEndMultiplier() = 1.0
    override fun getMaximumWarpLimit() = totalCap
    override fun getExtraWarpCostType() = extraCostType
    override fun getExtraWarpCostItem() = extraCostItem
    override fun getExtraWarpCostItemModel() = extraCostItemModel
    override fun getExtraWarpCostStart() = extraCostStart
    override fun getExtraWarpCostIncrease() = extraCostIncrease
    override fun getExtraWarpCostScaleEvery() = extraCostScaleEvery
    override fun getExtraWarpCostScaleMode() = extraCostScaleMode
    override fun isExtraWarpCostRefund() = extraCostRefund
    override fun isExtraWarpCostMenu() = false
    override fun getPlatformReplaceBlocks() = emptySet<String>()
    override fun getDefaultSkin() = "LODESTONE"
    override fun allowWarpsMenuViaCompass() = true
    override fun allowWarpsMenuViaWaystone() = true
    override fun hologramsEnabled() = true
    override fun worldNameEnabled() = true
    override fun bossBarEnabled() = true
    // Not called disabledWorlds: the property getter would clash with getDisabledWorlds() on the JVM
    var disabledWorldNames: Set<String> = emptySet()
    override fun getDisabledWorlds(): Set<String> = disabledWorldNames
    override fun warpGroupsEnabled() = true
    var moveRadius = 10.0
    override fun getWarpMoveRadius() = moveRadius
}

class TestAttributes(var warpLimit: Int = 1) : PlayerAttributeService {
    var teleportTimer = 0
    var teleportCooldown = 0
    override fun getWarpLimit(playerId: UUID) = warpLimit
    override fun getTeleportCost(playerId: UUID, worldName: String?) = 0.0
    override fun getTeleportTimer(playerId: UUID) = teleportTimer
    override fun getTeleportCooldown(playerId: UUID) = teleportCooldown
}

class TestPayments : PaymentService {
    var affordable = true
    var online = true
    val charged = mutableListOf<PaymentCost>()
    val refunded = mutableListOf<PaymentCost>()
    override fun canAfford(playerId: UUID, cost: PaymentCost) = affordable
    override fun charge(playerId: UUID, cost: PaymentCost): Boolean {
        if (!affordable) return false
        charged += cost
        return true
    }
    override fun canAffordXpPoints(playerId: UUID, points: Int) = affordable
    override fun chargeXpPoints(playerId: UUID, points: Int) = affordable
    override fun isOnline(playerId: UUID) = online
    override fun refund(playerId: UUID, cost: PaymentCost) { refunded += cost }
    override fun xpPointsForLevels(playerId: UUID, levels: Int) = levels * 10
    override fun formatMoney(amount: Double) = amount.toString()
}

class TestPendingRefunds : PendingRefunds {
    val waiting = mutableMapOf<UUID, MutableList<PaymentCost>>()
    override fun add(playerId: UUID, cost: PaymentCost) { waiting.getOrPut(playerId) { mutableListOf() }.add(cost) }
    override fun take(playerId: UUID): List<PaymentCost> = waiting.remove(playerId).orEmpty()
}

class TestWarpRepository : WarpRepository {
    val warps = LinkedHashMap<UUID, Warp>()
    var failOnAdd: RuntimeException? = null
    override fun getAll(): Set<Warp> = warps.values.toSet()
    override fun getById(id: UUID) = warps[id]
    override fun getByPlayer(playerId: UUID) = warps.values.filter { it.playerId == playerId }
    override fun getByWorld(worldId: UUID) = warps.values.filter { it.worldId == worldId }
    override fun getByName(playerId: UUID, name: String) =
        warps.values.firstOrNull { it.playerId == playerId && it.name == name }
    override fun getByPosition(position: Position3D, worldId: UUID) =
        warps.values.firstOrNull { it.position == position && it.worldId == worldId }
    override fun add(warp: Warp) {
        failOnAdd?.let { throw it }
        warps[warp.id] = warp
    }
    override fun update(warp: Warp) { warps[warp.id] = warp }
    override fun remove(id: UUID) { warps.remove(id) }
}

class TestDiscoveries : DiscoveryRepository {
    val discoveries = mutableListOf<Discovery>()
    override fun getByWarp(warpId: UUID) = discoveries.filter { it.warpId == warpId }.toSet()
    override fun getByPlayer(playerId: UUID) = discoveries.filter { it.playerId == playerId }.toSet()
    override fun getByWarpAndPlayer(warpId: UUID, playerId: UUID) =
        discoveries.firstOrNull { it.warpId == warpId && it.playerId == playerId }
    override fun add(discovery: Discovery) { discoveries += discovery }
    override fun update(discovery: Discovery) {}
    override fun remove(warpId: UUID, playerId: UUID) {
        discoveries.removeAll { it.warpId == warpId && it.playerId == playerId }
    }
    override fun count() = discoveries.size
}

/** Records every structure, particle, hologram and event call, and can be told to fail one of them. */
open class TestWorldEffects : StructureBuilderService, StructureParticleService, HologramService, WarpEventPublisher {
    val calls = mutableListOf<String>()
    var lastModified: Pair<Warp, Warp>? = null  // (old, new) from the last warpModified
    var lastDeleted: Warp? = null
    var failOnSpawnStructure: RuntimeException? = null
    var failOnRemoveHologram: RuntimeException? = null
    /** The block name inspectSpot reports as standing in the way; null = the spot is clear. */
    var spotBlocker: String? = null

    override fun spawnStructure(warp: Warp) { calls += "spawnStructure"; failOnSpawnStructure?.let { throw it } }
    override fun inspectSpot(warp: Warp, onResult: (String?) -> Unit) { calls += "inspectSpot"; onResult(spotBlocker) }
    override fun updateStructure(warp: Warp) { calls += "updateStructure" }
    override fun revertStructure(warp: Warp) { calls += "revertStructure" }
    override fun destroyStructure(warp: Warp) { calls += "destroyStructure" }
    override fun spawnParticles(warp: Warp) { calls += "spawnParticles" }
    override fun removeParticles(warp: Warp) { calls += "removeParticles" }
    override fun spawnHologram(warp: Warp) { calls += "spawnHologram" }
    override fun updateHologram(warp: Warp) { calls += "updateHologram" }
    override fun removeHologram(warp: Warp) { calls += "removeHologram"; failOnRemoveHologram?.let { throw it } }
    override fun warpCreated(warp: Warp) { calls += "warpCreated" }
    override fun warpDeleted(warp: Warp) { calls += "warpDeleted"; lastDeleted = warp }
    override fun warpDiscovered(playerId: UUID, warpId: UUID) { calls += "warpDiscovered" }
    override fun warpModified(oldWarp: Warp, newWarp: Warp) { calls += "warpModified"; lastModified = oldWarp to newWarp }
    override fun warpTeleported(playerId: UUID, warp: Warp) { calls += "warpTeleported" }
    override fun warpUsed(playerId: UUID, warp: Warp) { calls += "warpUsed" }
}

/** A waystone at [position] in [world], for tests where the place matters. */
fun testWarpAt(owner: UUID, position: Position3D, world: UUID = UUID.randomUUID(), name: String = "w" + UUID.randomUUID()) =
    Warp(world, owner, position, name, "LODESTONE")

/** A waystone owned by [owner] with a unique name, for filling a repository up to a player's limit. */
fun testWarp(owner: UUID, name: String = "w" + UUID.randomUUID()) =
    Warp(UUID.randomUUID(), owner, Position3D(0, 0, 0), name, "LODESTONE")
