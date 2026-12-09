package dev.mizarc.waystonewarps.application.lifecycle

import dev.mizarc.waystonewarps.application.TestAttributes
import dev.mizarc.waystonewarps.application.TestDiscoveries
import dev.mizarc.waystonewarps.application.TestPayments
import dev.mizarc.waystonewarps.application.TestPlayerFx
import dev.mizarc.waystonewarps.application.TestWorldEffects
import dev.mizarc.waystonewarps.application.actions.cost.TeleportDistanceCost
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportChecks
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayerImmediately
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.results.TeleportResult
import dev.mizarc.waystonewarps.application.services.TeleportCostSettings
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.testWarpAt
import dev.mizarc.waystonewarps.domain.positioning.Position3D
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.infrastructure.persistence.playerstate.PlayerStateRepositoryMemory
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.util.UUID

/**
 * A pure copy of the order `TeleportationServiceBukkit.teleportPlayer` follows (checks, the move, then the charge and
 * the cooldown), built from the real [TeleportChecks] and [TeleportDistanceCost], and run through the real
 * [TeleportPlayer]. The Bukkit service cannot run in a unit test; if its order changes, change [teleport] too.
 */
class TeleportRig {
    val me: UUID = UUID.randomUUID()
    val owner: UUID = UUID.randomUUID()
    val overworld: UUID = UUID.randomUUID()
    val nether: UUID = UUID.randomUUID()
    var playerWorld: UUID = overworld
    var px = 0.0
    var pz = 0.0
    var canTeleport = true
    var canInterworld = true
    var bypassCost = false
    var cooldown = 0L
    var lastTeleport = 0L
    var now = 1_000_000L
    var disabled: Set<UUID> = emptySet()
    var regionOk = true
    var eventCancelled = false
    var defaultCost = TeleportCostSettings(false, CostType.ITEM, "ENDER_PEARL", "", 1.0, false, 1, 1, 100.0)
    val worldCost = HashMap<UUID, TeleportCostSettings>()
    val payments = TestPayments()
    val moved = mutableListOf<Warp>()
    private val attributes = TestAttributes()
    private val fx = TestPlayerFx()
    private val effects = TestWorldEffects()
    private val discoveries = TestDiscoveries()
    private val states = PlayerStateRepositoryMemory()

    fun costFor(world: UUID): TeleportCostSettings = worldCost[world] ?: defaultCost

    fun warp(world: UUID, x: Int = 0, z: Int = 0): Warp = testWarpAt(owner, Position3D(x, 64, z), world)

    /** The amount for [warp]: the destination world's settings decide, and only ITEM costs scale with distance. */
    fun amount(warp: Warp): Double {
        val s = costFor(warp.worldId)
        if (s.type != CostType.ITEM || !s.distanceScaling) return s.amount
        if (playerWorld != warp.worldId) return s.max.toDouble()
        val d = TeleportDistanceCost.distance(px, pz, 1.0, warp.position.x.toDouble(), warp.position.z.toDouble(), 1.0)
        return TeleportDistanceCost.cost(d, s.min, s.max, s.scaleDistance).toDouble()
    }

    fun price(warp: Warp): PaymentCost {
        val s = costFor(warp.worldId)
        return PaymentCost(s.type, s.item, s.itemModel.takeIf { it.isNotBlank() }, amount(warp))
    }

    private fun charges(warp: Warp) = costFor(warp.worldId).enabled && !bypassCost

    fun teleport(warp: Warp): TeleportResult {
        val check = TeleportChecks.check(TeleportChecks.Input(
            hasTeleportPermission = canTeleport, cooldownSeconds = cooldown, lastTeleportMillis = lastTeleport,
            nowMillis = now, sameWorld = playerWorld == warp.worldId, sameWorldGroup = false,
            hasInterworldGroupPermission = false, hasInterworldPermission = canInterworld,
            canAffordCost = !charges(warp) || payments.canAfford(me, price(warp)),
            warpIsPrivate = false, isOwner = false, isWhitelisted = false, hasPrivateBypass = false,
            worldDisabled = warp.worldId in disabled, regionAllows = regionOk
        ))
        if (check != TeleportResult.SUCCESS) return check
        if (eventCancelled) return TeleportResult.FAILED
        moved += warp
        if (charges(warp)) payments.charge(me, price(warp))
        lastTeleport = now
        return TeleportResult.SUCCESS
    }

    private val service = object : TeleportationService {
        override fun teleportPlayer(playerId: UUID, warp: Warp) = teleport(warp)
        override fun scheduleDelayedTeleport(
            playerId: UUID, warp: Warp, delaySeconds: Int, onSuccess: () -> Unit, onPending: () -> Unit,
            onInsufficientFunds: () -> Unit, onCanceled: () -> Unit, onWorldNotFound: () -> Unit, onLocked: () -> Unit,
            onFailure: () -> Unit, onPermissionDenied: () -> Unit, onInterworldPermissionDenied: () -> Unit,
            onCooldown: (secondsRemaining: Int) -> Unit
        ) {}
        override fun cancelPendingTeleport(playerId: UUID) = Result.success(Unit)
        override fun calculateCost(playerId: UUID, warp: Warp) = amount(warp).toInt()
    }

    /** One instant teleport through the real action: the callback that fired, exactly one. */
    fun go(warp: Warp): String {
        attributes.teleportCooldown = cooldown.toInt()
        val log = mutableListOf<String>()
        TeleportPlayer(service, attributes, fx, fx, discoveries, effects, TeleportPlayerImmediately(service), states).execute(
            me, warp,
            onSuccess = { log += "success" }, onPending = { log += "pending" },
            onInsufficientFunds = { log += "insufficientFunds" }, onCanceled = { log += "canceled" },
            onWorldNotFound = { log += "worldNotFound" }, onLocked = { log += "locked" }, onFailure = { log += "failure" },
            onPermissionDenied = { log += "permissionDenied" },
            onInterworldPermissionDenied = { log += "interworldPermissionDenied" },
            onCooldown = { log += "cooldown" }
        )
        return log.single()
    }
}
