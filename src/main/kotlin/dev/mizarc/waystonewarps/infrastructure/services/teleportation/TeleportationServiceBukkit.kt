package dev.mizarc.waystonewarps.infrastructure.services.teleportation

import dev.mizarc.waystonewarps.application.results.TeleportResult
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.MovementMonitorService
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.services.TownyService
import dev.mizarc.waystonewarps.application.services.WorldGroupService
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.domain.playerstate.PlayerState
import dev.mizarc.waystonewarps.domain.playerstate.PlayerStateRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.infrastructure.mappers.toLocation
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.actions.cost.TeleportDistanceCost
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.data.type.Snow
import org.bukkit.entity.Player
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class TeleportationServiceBukkit(private val playerAttributeService: PlayerAttributeService,
                                 private val configService: ConfigService,
                                 private val movementMonitorService: MovementMonitorService,
                                 private val whitelistRepository: WhitelistRepository,
                                 private val playerStateRepository: PlayerStateRepository,
                                 private val scheduler: SchedulerService,
                                 private val paymentService: PaymentService,
                                 private val townyService: TownyService?,
                                 private val worldGroupService: WorldGroupService?,
                                 private val platform: PlatformScheduler): TeleportationService {
    private val activeTeleportations = ConcurrentHashMap<UUID, PendingTeleport>()

    override fun teleportPlayer(playerId: UUID, warp: Warp): TeleportResult {
        // Player data
        val player = Bukkit.getPlayer(playerId) ?: return TeleportResult.FAILED

        // Check base teleport permission
        if (!player.hasPermission("waystonewarps.teleport")) {
            return TeleportResult.PERMISSION_DENIED
        }

        // Check cooldown
        val cooldownSeconds = playerAttributeService.getTeleportCooldown(playerId)
        val cooldownMs = cooldownSeconds * 1000L
        val lastTeleport = getPlayerState(playerId).lastTeleportTime
        if (cooldownSeconds > 0 && lastTeleport > 0L && System.currentTimeMillis() - lastTeleport < cooldownMs) {
            return TeleportResult.ON_COOLDOWN
        }

        // Check inter-world/inter-world-group teleport permission if changing worlds
        val currentWorld = player.world.uid
        var hasCrossWorld = false

        if (warp.worldId == currentWorld) {
            hasCrossWorld = true
        } else if (
            worldGroupService != null &&
            worldGroupService.inSameGroup(
                warp.worldId,
                currentWorld
            ) &&
            player.hasPermission("waystonewarps.teleport.interworldgroup")
        ) {
            hasCrossWorld = true
        } else if (warp.worldId != currentWorld && player.hasPermission("waystonewarps.teleport.interworld")) {
            hasCrossWorld = true
        }
        if (!hasCrossWorld) {
            return TeleportResult.INTERWORLD_PERMISSION_DENIED
        }

        // Check for cost
        val result = hasCost(player, warp)
        if (!result) return TeleportResult.INSUFFICIENT_FUNDS

        // Check for lock
        if (warp.accessLevel == WarpAccess.PRIVATE && warp.playerId != playerId && !whitelistRepository.isWhitelisted(warp.id, playerId)
                && !player.hasPermission("waystonewarps.bypass.private_access"))
            return TeleportResult.LOCKED

        // Location data
        val world = Bukkit.getWorld(warp.worldId) ?: return TeleportResult.WORLD_NOT_FOUND
        val warpLocation = warp.position.toLocation(world)
        warpLocation.x += 0.5
        warpLocation.y += 1
        warpLocation.z += 0.5

        // Generate offset location based on player pitch and yaw
        val offsetLocation = getOffsetLocation(warpLocation, player.yaw)
        offsetLocation.pitch = player.pitch
        offsetLocation.yaw = player.yaw
        offsetLocation.add(0.0, -2.0, 0.0)

        // Teleports the player instantaneously
        deductCost(player, warp)
        if (platform.isFolia) {
            teleportOnFolia(player, warp.position.toLocation(world), offsetLocation)
            getPlayerState(playerId).lastTeleportTime = System.currentTimeMillis()
            return TeleportResult.SUCCESS
        }
        clearArea(warp.position.toLocation(world), player.yaw)
        buildPlatform(warp.position.toLocation(world))
        player.addPotionEffect(PotionEffect(PotionEffectType.RESISTANCE, 200, 4, false, false))
        player.teleport(offsetLocation)
        getPlayerState(playerId).lastTeleportTime = System.currentTimeMillis()
        return TeleportResult.SUCCESS
    }

    /**
     * Folia can't move a player and edit blocks around the destination in one step, because the player and the
     * destination are usually owned by different regions. So the landing spot is prepared on the region that owns it
     * (loading the chunk first if needed) and the player is then moved with an asynchronous teleport.
     * Runs on the player's own thread up to the point of handing over.
     */
    private fun teleportOnFolia(player: Player, warpLocation: Location, destination: Location) {
        val yaw = player.yaw
        player.addPotionEffect(PotionEffect(PotionEffectType.RESISTANCE, 200, 4, false, false))
        platform.runAtLocationLoaded(warpLocation) {
            clearArea(warpLocation, yaw)
            buildPlatform(warpLocation)
            player.teleportAsync(destination).whenComplete { moved, error ->
                if (error != null || moved != true) {
                    Bukkit.getLogger().warning("WaystoneWarps: teleport of ${player.name} did not complete" +
                            (error?.let { ": ${it.message}" } ?: " (cancelled by another plugin)"))
                }
            }
        }
    }

    override fun scheduleDelayedTeleport(playerId: UUID, warp: Warp, delaySeconds: Int, onSuccess: () -> Unit,
                                         onPending: () -> Unit, onInsufficientFunds: () -> Unit, onCanceled: () -> Unit,
                                         onWorldNotFound: () -> Unit, onLocked: () -> Unit, onFailure: () -> Unit,
                                         onPermissionDenied: () -> Unit, onInterworldPermissionDenied: () -> Unit,
                                         onCooldown: (secondsRemaining: Int) -> Unit) {
        // Cancel existing pending teleport if any
        activeTeleportations[playerId]?.let {
            it.taskHandle.cancel()
            movementMonitorService.stopMonitoringPlayer(playerId)
            getPlayerState(playerId).isTeleporting = false
            it.onCanceled()
        }

        // Get player object
        val player = Bukkit.getPlayer(playerId)
        if (player == null) {
            onFailure()
            return
        }

        // Cancel if on cooldown
        val cooldownSeconds = playerAttributeService.getTeleportCooldown(playerId)
        val cooldownMs = cooldownSeconds * 1000L
        val lastTeleport = getPlayerState(playerId).lastTeleportTime
        if (cooldownSeconds > 0 && lastTeleport > 0L && System.currentTimeMillis() - lastTeleport < cooldownMs) {
            val secondsRemaining = ((cooldownMs - (System.currentTimeMillis() - lastTeleport)) / 1000 + 1).toInt()
            onCooldown(secondsRemaining)
            return
        }

        // Cancel if player doesn't have the funds to teleport
        val result = hasCost(player, warp)
        if (!result) {
            onInsufficientFunds()
            return
        }

        // Cancel if locked
        if (warp.accessLevel == WarpAccess.PRIVATE && warp.playerId != playerId && !whitelistRepository.isWhitelisted(warp.id, playerId)
                && !player.hasPermission("waystonewarps.bypass.private_access")) {
            onLocked()
            return
        }

        // Check for instant teleport if no timer
        if (playerAttributeService.getTeleportTimer(playerId) <= 0) {
            val teleportResult = teleportPlayer(playerId, warp)
            if (teleportResult == TeleportResult.SUCCESS) {
                onSuccess()
            } else {
                // Handle other teleport results if needed
                when (teleportResult) {
                    TeleportResult.INSUFFICIENT_FUNDS -> onInsufficientFunds()
                    TeleportResult.WORLD_NOT_FOUND -> onWorldNotFound()
                    TeleportResult.LOCKED -> onLocked()
                    TeleportResult.FAILED -> onFailure()
                    TeleportResult.PERMISSION_DENIED -> onPermissionDenied()
                    TeleportResult.INTERWORLD_PERMISSION_DENIED -> onInterworldPermissionDenied()
                    TeleportResult.ON_COOLDOWN -> onFailure()
                }
            }
            return
        }

        // Schedule the new teleportation task
        getPlayerState(playerId).isTeleporting = true
        // Runs on the player's own thread. If they leave while waiting, the teleport is treated as cancelled.
        val taskHandle = scheduler.scheduleForPlayer(playerId, delaySeconds * 20L, onRetired = {
            movementMonitorService.stopMonitoringPlayer(playerId)
            activeTeleportations.remove(playerId)
            getPlayerState(playerId).isTeleporting = false
            onCanceled()
        }) {
            movementMonitorService.stopMonitoringPlayer(playerId)
            activeTeleportations.remove(playerId)
            getPlayerState(playerId).isTeleporting = false
            val teleportResult = teleportPlayer(playerId, warp)
            when (teleportResult) {
                TeleportResult.SUCCESS -> onSuccess()
                TeleportResult.INSUFFICIENT_FUNDS -> onInsufficientFunds()
                TeleportResult.WORLD_NOT_FOUND -> onWorldNotFound()
                TeleportResult.LOCKED -> onLocked()
                TeleportResult.FAILED -> onFailure()
                TeleportResult.PERMISSION_DENIED -> onPermissionDenied()
                TeleportResult.INTERWORLD_PERMISSION_DENIED -> onInterworldPermissionDenied()
                TeleportResult.ON_COOLDOWN -> onFailure()
            }
        }

        // Monitor for player movement
        movementMonitorService.monitorPlayerMovement(playerId) {
            taskHandle.cancel()
            movementMonitorService.stopMonitoringPlayer(playerId)
            activeTeleportations.remove(playerId)
            getPlayerState(playerId).isTeleporting = false
            onCanceled()
        }

        // Store the pending teleport
        activeTeleportations[playerId] = PendingTeleport(taskHandle, onCanceled)
        onPending()
    }

    override fun cancelPendingTeleport(playerId: UUID): Result<Unit> {
        val pendingTeleport = activeTeleportations.remove(playerId)
            ?: return Result.failure(Exception("No pending teleport to cancel."))
        movementMonitorService.stopMonitoringPlayer(playerId)
        pendingTeleport.taskHandle.cancel()
        getPlayerState(playerId).isTeleporting = false
        pendingTeleport.onCanceled()
        return Result.success(Unit)
    }

    override fun calculateCost(playerId: UUID, warp: Warp): Int {
        val settings = configService.getTeleportCostSettings(Bukkit.getWorld(warp.worldId)?.name)
        if (!settings.enabled) return 0
        val player = Bukkit.getPlayer(playerId) ?: return settings.max
        if (player.hasPermission("waystonewarps.bypass.cost")) return 0
        return calculateCostInternal(player, warp).toInt()
    }

    /** How far a world's X and Z count in overworld blocks. Only differs from 1 when dimension scaling is on. */
    private fun coordinateScale(world: World): Double {
        if (!configService.isTeleportCostDimensionScaling()) return 1.0
        return when (world.environment) {
            World.Environment.NETHER -> configService.getTeleportCostNetherMultiplier()
            World.Environment.THE_END -> configService.getTeleportCostEndMultiplier()
            else -> 1.0
        }
    }

    private fun calculateCostInternal(player: Player, warp: Warp): Double {
        // The world being teleported to decides which cost settings apply
        val destination = Bukkit.getWorld(warp.worldId)
        val settings = configService.getTeleportCostSettings(destination?.name)
        val baseCost = playerAttributeService.getTeleportCost(player.uniqueId, destination?.name)

        // Same-town travel is free (same world only; cross-world towns are not considered)
        if (townyService != null && player.world.uid == warp.worldId) {
            val warpLocation = warp.position.toLocation(player.world)
            if (townyService.hasFreeTravel(player.location, warpLocation)) return 0.0
        }

        if (settings.type != CostType.ITEM) return baseCost
        if (!settings.distanceScaling) return baseCost
        if (destination == null) return settings.max.toDouble()

        // Different worlds always cost the most, unless dimension scaling is on and the two are different kinds of
        // dimension (such as overworld and nether), whose coordinates can be compared once scaled
        val sameWorld = player.world.uid == warp.worldId
        val comparable = configService.isTeleportCostDimensionScaling() &&
                player.world.environment != destination.environment
        if (!sameWorld && !comparable) return settings.max.toDouble()

        val distance = TeleportDistanceCost.distance(
            player.location.x, player.location.z, coordinateScale(player.world),
            warp.position.x.toDouble(), warp.position.z.toDouble(), coordinateScale(destination)
        )
        return TeleportDistanceCost.cost(distance, settings.min, settings.max, settings.scaleDistance).toDouble()
    }

    private fun teleportCost(warp: Warp, player: Player): PaymentCost {
        val settings = configService.getTeleportCostSettings(Bukkit.getWorld(warp.worldId)?.name)
        return PaymentCost(
            type = settings.type,
            item = settings.item,
            itemModel = settings.itemModel.takeIf { it.isNotBlank() },
            amount = calculateCostInternal(player, warp)
        )
    }

    private fun hasCost(player: Player, warp: Warp): Boolean {
        if (!configService.getTeleportCostSettings(Bukkit.getWorld(warp.worldId)?.name).enabled) return true
        if (player.hasPermission("waystonewarps.bypass.cost")) return true
        return paymentService.canAfford(player.uniqueId, teleportCost(warp, player))
    }

    private fun deductCost(player: Player, warp: Warp) {
        if (!configService.getTeleportCostSettings(Bukkit.getWorld(warp.worldId)?.name).enabled) return
        if (player.hasPermission("waystonewarps.bypass.cost")) return
        paymentService.charge(player.uniqueId, teleportCost(warp, player))
    }

    private fun getLandingOffset(playerYaw: Float): Pair<Int, Int> {
        return if (playerYaw >= -22.5 && playerYaw < 22.5) Pair(0, 1)       // SOUTH
        else if (playerYaw >= 22.5 && playerYaw < 67.5) Pair(-1, 1)         // SOUTH_EAST
        else if (playerYaw >= 67.5 && playerYaw < 112.5) Pair(-1, 0)        // EAST
        else if (playerYaw >= 112.5 && playerYaw < 157.5) Pair(-1, -1)      // NORTH_EAST
        else if (playerYaw >= 157.5 || playerYaw < -157.5) Pair(0, -1)      // NORTH
        else if (playerYaw >= -157.5 && playerYaw < -112.5) Pair(1, -1)     // NORTH_WEST
        else if (playerYaw >= -112.5 && playerYaw < -67.5) Pair(1, 0)       // WEST
        else Pair(1, 1)                                                       // SOUTH_WEST
    }

    private fun getOffsetLocation(location: Location, playerYaw: Float): Location {
        val (dx, dz) = getLandingOffset(playerYaw)
        return location.add(dx.toDouble(), 0.0, dz.toDouble())
    }


    private data class PendingTeleport(
        val taskHandle: Task,
        val onCanceled: () -> Unit
    )

    private fun getPlayerState(playerId: UUID): PlayerState {
        val existing = playerStateRepository.getById(playerId)
        if (existing != null) return existing

        val state = PlayerState(playerId)
        playerStateRepository.add(state)
        return state
    }

    private fun clearArea(location: Location, playerYaw: Float) {
        val (dx, dz) = getLandingOffset(playerYaw)
        // Clear only the two blocks the player will occupy at the landing spot (feet and head)
        for (dy in -1..0) {
            val block = location.world.getBlockAt(location.blockX + dx, location.blockY + dy, location.blockZ + dz)
            if (!block.type.isAir && !isHarmlessToStandIn(block)) {
                block.breakNaturally()
            }
        }
    }

    /**
     * Thin blocks (carpets, pressure plates, rails, a few layers of snow and similar) don't get in the player's
     * way, so they are left alone instead of being broken when someone teleports onto them.
     */
    private fun isHarmlessToStandIn(block: Block): Boolean {
        val type = block.type
        val name = type.name
        if (name.endsWith("_CARPET") || name.endsWith("_PRESSURE_PLATE") || name.endsWith("RAIL")) return true
        return when (type) {
            Material.REPEATER, Material.COMPARATOR, Material.REDSTONE_WIRE, Material.LILY_PAD -> true
            Material.SNOW -> ((block.blockData as? Snow)?.layers ?: Int.MAX_VALUE) <= 3
            else -> false
        }
    }

    private fun buildPlatform(location: Location) {
        for (x in -1..1) {
            for (z in -1..1) {
                val block = location.world.getBlockAt(location.blockX + x, location.blockY - 2, location.blockZ + z)

                if (block.type in configService.getPlatformReplaceBlocks().mapNotNull { it ->
                        runCatching { Material.valueOf(it) }.getOrNull() }) {
                    block.breakNaturally()
                    block.type = Material.COBBLESTONE
                }
            }
        }
    }
}
