package dev.mizarc.waystonewarps.infrastructure.services.teleportation

import dev.mizarc.waystonewarps.application.actions.teleport.ArrivalProtection
import dev.mizarc.waystonewarps.application.actions.teleport.LeashedSelection
import dev.mizarc.waystonewarps.application.actions.teleport.MountTransport
import dev.mizarc.waystonewarps.application.actions.teleport.PetSelection
import dev.mizarc.waystonewarps.application.actions.teleport.TeleportChecks
import dev.mizarc.waystonewarps.application.results.TeleportResult
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.MovementMonitorService
import dev.mizarc.waystonewarps.application.services.AllowAllRegionRules
import dev.mizarc.waystonewarps.application.services.PlayerAttributeService
import dev.mizarc.waystonewarps.application.services.RegionFlag
import dev.mizarc.waystonewarps.application.services.RegionRules
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.services.TownyService
import dev.mizarc.waystonewarps.application.services.WorldGroupService
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.application.services.scheduling.Task
import dev.mizarc.waystonewarps.domain.playerstate.PlayerState
import dev.mizarc.waystonewarps.domain.playerstate.PlayerStateRepository
import dev.mizarc.waystonewarps.domain.positioning.LandingSpot
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.infrastructure.mappers.toLocation
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.actions.cost.TeleportDistanceCost
import dev.mizarc.waystonewarps.infrastructure.services.SkinEffectPlayer
import dev.mizarc.waystonewarps.infrastructure.services.scheduling.PlatformScheduler
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.Container
import org.bukkit.block.data.type.Snow
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.Tameable
import org.bukkit.entity.AbstractHorse
import org.bukkit.entity.Sittable
import org.bukkit.inventory.ItemStack
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.CompletableFuture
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
                                 private val platform: PlatformScheduler,
                                 private val skinEffects: SkinEffectPlayer,
                                 private val regionRules: RegionRules = AllowAllRegionRules): TeleportationService {
    private val activeTeleportations = ConcurrentHashMap<UUID, PendingTeleport>()

    override fun teleportPlayer(playerId: UUID, warp: Warp): TeleportResult {
        val player = Bukkit.getPlayer(playerId) ?: return TeleportResult.FAILED

        // Every rule (permission, cooldown, world, cost, lock) in one place
        val check = checkTeleport(player, warp)
        if (check != TeleportResult.SUCCESS) return check

        // Location data
        val world = Bukkit.getWorld(warp.worldId) ?: return TeleportResult.WORLD_NOT_FOUND
        val warpLocation = warp.position.toLocation(world)
        val yaw = player.yaw
        val pitch = player.pitch

        // Taken before the move, while the companions (pets, leashed mobs, the mount) are still next to the player
        val origin = player.location
        val companions = collectCompanions(player)

        if (platform.isFolia) {
            skinEffects.departure(origin, warp.block)
            teleportOnFolia(player, warp, warpLocation, yaw, pitch, companions)
            return TeleportResult.SUCCESS
        }

        // The player is only charged, put on cooldown and told it worked if the move really happened. Another plugin
        // can cancel a teleport, and the player must not pay for that.
        val destination = prepareLanding(warpLocation, yaw, pitch, companions.extraHeight)
        releaseLeads(companions)
        if (!player.teleport(destination)) {
            restoreLeads(player, companions)
            return TeleportResult.FAILED
        }
        player.addPotionEffect(PotionEffect(PotionEffectType.RESISTANCE, 200, 4, false, false))
        deductCost(player, warp)
        skinEffects.departure(origin, warp.block)
        skinEffects.arrival(destination, warp.block)
        sendCompanions(player, companions, destination)
        getPlayerState(playerId).lastTeleportTime = System.currentTimeMillis()
        return TeleportResult.SUCCESS
    }

    /**
     * Folia can't move a player and edit blocks around the destination in one step, because the player and the
     * destination are usually owned by different regions. So the landing spot is prepared on the region that owns it
     * (loading the chunk first if needed) and the player is then moved with an asynchronous teleport. The cost is
     * taken once the move has completed; the cooldown starts straight away so a second request can't slip in, and is
     * given back if the move fails.
     */
    private fun teleportOnFolia(player: Player, warp: Warp, warpLocation: Location, yaw: Float, pitch: Float,
                                companions: Companions) {
        val state = getPlayerState(player.uniqueId)
        val previousTeleportTime = state.lastTeleportTime
        state.lastTeleportTime = System.currentTimeMillis()
        player.addPotionEffect(PotionEffect(PotionEffectType.RESISTANCE, 200, 4, false, false))
        // Leads come off now, before the player leaves, or the leash would snap on its own and drop the lead item
        releaseLeads(companions)
        platform.runAtLocationLoaded(warpLocation) {
            val destination = prepareLanding(warpLocation, yaw, pitch, companions.extraHeight)
            player.teleportAsync(destination).whenComplete { moved, error ->
                if (error == null && moved == true) {
                    platform.runForEntity(player) {
                        deductCost(player, warp)
                        skinEffects.arrival(player.location, warp.block)
                    }
                    sendCompanions(player, companions, destination)
                } else {
                    restoreLeads(player, companions)
                    state.lastTeleportTime = previousTeleportTime
                    Bukkit.getLogger().warning("WaystoneWarps: teleport of ${player.name} did not complete" +
                            (error?.let { ": ${it.message}" } ?: " (cancelled by another plugin)"))
                }
            }
        }
    }

    /** Everything that travels with the player besides the player. [leashed] and [mount] are never also in [pets]. */
    private class Companions(val pets: List<Entity>, val leashed: List<LivingEntity>, val mount: LivingEntity?,
                             val mountLeashed: Boolean) {
        /** Extra clear blocks above the usual two that a big mount and its rider need at the landing spot. */
        val extraHeight: Int = mount?.let { MountTransport.headroom(it.height) - 2 } ?: 0
    }

    private val noCompanions = Companions(emptyList(), emptyList(), null, false)

    /**
     * Who follows [player]: tame pets (see [PetSelection]), mobs on the player's own lead and the mob the player rides.
     * Nothing when `teleport_pets` is off or the player lacks `waystonewarps.teleport.pets`. Must be called on the
     * player's own thread, before the move.
     */
    private fun collectCompanions(player: Player): Companions {
        if (!configService.isTeleportPets() || !player.hasPermission("waystonewarps.teleport.pets")) return noCompanions
        val mount = if (configService.isTeleportMounts()) rideableMount(player) else null
        val leashed = if (configService.isTeleportLeashed()) collectLeashed(player, mount) else emptyList()
        val taken = leashed.map { it.uniqueId }.toSet() + listOfNotNull(mount?.uniqueId)
        val pets = collectPets(player).filter { it.uniqueId !in taken }
        val mountLeashed = mount != null && configService.isTeleportLeashed() && isHeldBy(mount, player)
        return Companions(pets, leashed, mount, mountLeashed)
    }

    private fun isHeldBy(mob: LivingEntity, player: Player): Boolean = mob.isLeashed && mob.leashHolder.uniqueId == player.uniqueId

    /** The mob the player sits on, when it may come along (see [MountTransport.mayCarry]). */
    private fun rideableMount(player: Player): LivingEntity? {
        val mount = player.vehicle as? LivingEntity ?: return null
        if (mount.isInsideVehicle) return null
        val others = mount.passengers.count { it.uniqueId != player.uniqueId }
        return mount.takeIf { MountTransport.mayCarry(others, it.width, it.height, it.isValid && !it.isDead) }
    }

    /** Mobs on this player's lead (see [LeashedSelection]), apart from the mount. */
    private fun collectLeashed(player: Player, mount: LivingEntity?): List<LivingEntity> {
        val mobs = player.getNearbyEntities(LEASH_SEARCH, LEASH_SEARCH, LEASH_SEARCH)
            .filterIsInstance<LivingEntity>().filter { it.isLeashed && it.uniqueId != mount?.uniqueId }
        val chosen = LeashedSelection.select(mobs.map { mob ->
            LeashedSelection.Candidate(
                id = mob.uniqueId,
                distance = mob.location.distance(player.location),
                heldByPlayer = isHeldBy(mob, player),
                isBusy = mob.passengers.isNotEmpty() || mob.isInsideVehicle
            )
        }).toSet()
        return mobs.filter { it.uniqueId in chosen }
    }

    /**
     * The tame pets that follow [player] (see [PetSelection]). Must be called on the player's own thread.
     */
    private fun collectPets(player: Player): List<Entity> {
        val radius = configService.getTeleportPetsRadius()
        val animals = player.getNearbyEntities(radius, radius, radius).filterIsInstance<Tameable>()
        val candidates = animals.map { pet ->
            PetSelection.Candidate(
                id = pet.uniqueId,
                distance = pet.location.distance(player.location),
                isTamed = pet.isTamed,
                ownedByPlayer = pet.owner?.uniqueId == player.uniqueId,
                isSitting = (pet as? Sittable)?.isSitting == true,
                isMount = pet is AbstractHorse,
                isBusy = pet.passengers.isNotEmpty() || pet.isInsideVehicle
            )
        }
        val chosen = PetSelection.select(candidates, radius, configService.getTeleportPetsMax()).toSet()
        return animals.filter { it.uniqueId in chosen }
    }

    /**
     * Takes the lead off every leashed companion without dropping the lead item. A lead snaps (and drops an item) the
     * moment its holder is far away or in another world, so it is taken off first and put back after the move.
     */
    private fun releaseLeads(companions: Companions) {
        val leashedMount = if (companions.mountLeashed) companions.mount else null
        for (mob in companions.leashed + listOfNotNull(leashedMount)) {
            platform.runForEntity(mob) { if (mob.isValid && mob.isLeashed) mob.setLeashHolder(null) }
        }
    }

    /** The teleport did not happen: the leads go back on where the mobs still stand. */
    private fun restoreLeads(player: Player, companions: Companions) {
        val leashedMount = if (companions.mountLeashed) companions.mount else null
        for (mob in companions.leashed + listOfNotNull(leashedMount)) {
            platform.runForEntity(mob, onRetired = { giveLeadBack(player) }) { relead(player, mob) }
        }
    }

    /** Moves everyone to the player's landing spot, each on the thread that owns it. The mount goes first. */
    private fun sendCompanions(player: Player, companions: Companions, destination: Location) {
        companions.mount?.let { moveCompanion(player, it, destination, companions.mountLeashed, ride = true) }
        for (mob in companions.leashed) moveCompanion(player, mob, destination, leashed = true, ride = false)
        for (pet in companions.pets) moveCompanion(player, pet, destination, leashed = false, ride = false)
    }

    private fun moveCompanion(player: Player, mob: Entity, destination: Location, leashed: Boolean, ride: Boolean) {
        platform.runForEntity(mob, onRetired = { if (leashed) giveLeadBack(player) }) {
            if (!mob.isValid) {
                if (leashed) giveLeadBack(player)
                return@runForEntity
            }
            // The player has already left the mount, so nobody is aboard and it can be moved
            if (ride) mob.eject()
            val moved: CompletableFuture<Boolean> =
                if (platform.isFolia) mob.teleportAsync(destination) else CompletableFuture.completedFuture(mob.teleport(destination))
            moved.whenComplete { ok, error ->
                platform.runForEntity(mob, onRetired = { if (leashed) giveLeadBack(player) }) {
                    arrive(player, mob, ok == true && error == null, leashed, ride)
                }
            }
        }
    }

    /** Runs on the mob's thread once its move has finished (or failed): protection, lead and saddle. */
    private fun arrive(player: Player, mob: Entity, moved: Boolean, leashed: Boolean, ride: Boolean) {
        if (!mob.isValid) {
            if (leashed) giveLeadBack(player)
            return
        }
        if (!moved) {
            // It never left, and the player is gone, so a lead can't be put back
            if (leashed) giveLeadBack(player)
            return
        }
        // Nothing may hurt it right after arriving (lava next to the landing spot, fire, a fall, drowning)
        (mob as? LivingEntity)?.addPotionEffect(
            PotionEffect(PotionEffectType.RESISTANCE, ArrivalProtection.TICKS, ArrivalProtection.AMPLIFIER, false, false))
        if (leashed) relead(player, mob)
        if (ride && player.isOnline) runCatching { mob.addPassenger(player) }
    }

    /** Puts the lead back into the player's hand; when that is not possible the lead item is given instead. */
    private fun relead(player: Player, mob: Entity) {
        val living = mob as? LivingEntity
        if (living == null || !living.isValid || !player.isOnline) {
            giveLeadBack(player)
            return
        }
        if (isHeldBy(living, player)) return
        val held = runCatching { living.setLeashHolder(player) }.getOrDefault(false)
        if (!held) giveLeadBack(player)
    }

    /** A lead that could not be reattached is never lost: it goes into the inventory, or drops at the player's feet. */
    private fun giveLeadBack(player: Player) {
        if (!player.isOnline) return
        platform.runForEntity(player) {
            val rest = player.inventory.addItem(ItemStack(Material.LEAD))
            rest.values.forEach { player.world.dropItemNaturally(player.location, it) }
        }
    }

    /** Gathers the facts about this player and waystone and applies [TeleportChecks]. */
    private fun checkTeleport(player: Player, warp: Warp): TeleportResult {
        val playerId = player.uniqueId
        val currentWorld = player.world.uid
        val sameWorld = warp.worldId == currentWorld
        return TeleportChecks.check(TeleportChecks.Input(
            hasTeleportPermission = player.hasPermission("waystonewarps.teleport"),
            cooldownSeconds = playerAttributeService.getTeleportCooldown(playerId).toLong(),
            lastTeleportMillis = getPlayerState(playerId).lastTeleportTime,
            nowMillis = System.currentTimeMillis(),
            sameWorld = sameWorld,
            sameWorldGroup = !sameWorld && worldGroupService != null && worldGroupService.inSameGroup(warp.worldId, currentWorld),
            hasInterworldGroupPermission = player.hasPermission("waystonewarps.teleport.interworldgroup"),
            hasInterworldPermission = player.hasPermission("waystonewarps.teleport.interworld"),
            canAffordCost = hasCost(player, warp),
            warpIsPrivate = warp.accessLevel == WarpAccess.PRIVATE,
            isOwner = warp.playerId == playerId,
            isWhitelisted = whitelistRepository.isWhitelisted(warp.id, playerId),
            hasPrivateBypass = player.hasPermission("waystonewarps.bypass.private_access"),
            worldDisabled = Bukkit.getWorld(warp.worldId)?.name?.let { configService.isWorldDisabled(it) } == true,
            // The destination's region decides, like the teleport cost
            regionAllows = regionRules.allows(RegionFlag.USE, playerId, warp.worldId, warp.position.x, warp.position.y, warp.position.z)
        ))
    }

    private fun cooldownRemainingSeconds(playerId: UUID): Int {
        return TeleportChecks.cooldownRemainingSeconds(
            playerAttributeService.getTeleportCooldown(playerId).toLong(),
            getPlayerState(playerId).lastTeleportTime, System.currentTimeMillis())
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

        // Tells the caller what happened using whichever callback fits
        fun report(result: TeleportResult) {
            when (result) {
                TeleportResult.SUCCESS -> onSuccess()
                TeleportResult.INSUFFICIENT_FUNDS -> onInsufficientFunds()
                TeleportResult.WORLD_NOT_FOUND -> onWorldNotFound()
                TeleportResult.LOCKED -> onLocked()
                TeleportResult.FAILED -> onFailure()
                TeleportResult.PERMISSION_DENIED, TeleportResult.REGION_DENIED -> onPermissionDenied()
                TeleportResult.INTERWORLD_PERMISSION_DENIED -> onInterworldPermissionDenied()
                TeleportResult.ON_COOLDOWN -> onCooldown(cooldownRemainingSeconds(playerId).coerceAtLeast(1))
            }
        }

        // Get player object
        val player = Bukkit.getPlayer(playerId)
        if (player == null) {
            onFailure()
            return
        }

        // Stop straight away if the player may not teleport (permission, cooldown, world, funds, lock), instead of
        // making them wait out the timer first
        val check = checkTeleport(player, warp)
        if (check != TeleportResult.SUCCESS) {
            report(check)
            return
        }

        // Instant teleport if there is no timer
        if (playerAttributeService.getTeleportTimer(playerId) <= 0) {
            report(teleportPlayer(playerId, warp))
            return
        }

        // Where the player stood when the timer started. Movement events are not sent for everything (a rider in a
        // boat or on a horse, for one), so the position is also compared when the timer ends.
        val startWorld = player.world.uid
        val startBlock = Triple(player.location.blockX, player.location.blockY, player.location.blockZ)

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
            val current = Bukkit.getPlayer(playerId)
            val moved = current != null && (current.world.uid != startWorld ||
                    Triple(current.location.blockX, current.location.blockY, current.location.blockZ) != startBlock)
            if (moved) {
                onCanceled()
            } else {
                report(teleportPlayer(playerId, warp))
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

    /**
     * Gets the landing spot ready and returns where to put the player. The column in the direction the player faces
     * is used unless something is in the way; then the best of the other seven is picked (see [LandingSpot]). Blocks
     * are only broken when there is no clear column, and containers and unbreakable blocks are never touched.
     * Runs on the thread that owns the waystone.
     */
    private fun prepareLanding(warpLocation: Location, yaw: Float, pitch: Float, extraHeight: Int = 0): Location {
        val world = warpLocation.world
        val x = warpLocation.blockX
        val y = warpLocation.blockY
        val z = warpLocation.blockZ
        val replaceable = platformBlocks()

        val (dx, dz) = LandingSpot.choose(yaw) { offsetX, offsetZ ->
            val floor = world.getBlockAt(x + offsetX, y - 2, z + offsetZ)
            LandingSpot.Candidate(
                feet = cellOf(world.getBlockAt(x + offsetX, y - 1, z + offsetZ)),
                // A big mount needs more than head height: the whole column above the feet counts as "head"
                head = LandingSpot.worst((0..extraHeight).map { cellOf(world.getBlockAt(x + offsetX, y + it, z + offsetZ)) }),
                floorOk = floor.type.isSolid || floor.type in replaceable
            )
        } ?: LandingSpot.preferred(yaw)

        // Clear only the blocks the player (and a mount, if any) will occupy. Anything that must not be broken stays.
        for (dy in -1..extraHeight) {
            val block = world.getBlockAt(x + dx, y + dy, z + dz)
            if (cellOf(block) == LandingSpot.Cell.CLEARABLE) block.breakNaturally()
        }
        buildPlatform(warpLocation, replaceable)
        return Location(world, x + dx + 0.5, y - 1.0, z + dz + 0.5, yaw, pitch)
    }

    /** What a block means to a player landing in it: nothing in the way, safe to break, or off limits. */
    private fun cellOf(block: Block): LandingSpot.Cell {
        val type = block.type
        if (type.isAir || isHarmlessToStandIn(block)) return LandingSpot.Cell.FREE
        if (type == Material.LAVA) return LandingSpot.Cell.BLOCKED
        if (type in HAZARDS) return LandingSpot.Cell.CLEARABLE
        if (block.isLiquid || block.isPassable) return LandingSpot.Cell.FREE
        if (type.hardness < 0f || block.getState(false) is Container) return LandingSpot.Cell.BLOCKED
        return LandingSpot.Cell.CLEARABLE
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

    private fun buildPlatform(location: Location, replaceable: Set<Material>) {
        for (x in -1..1) {
            for (z in -1..1) {
                val block = location.world.getBlockAt(location.blockX + x, location.blockY - 2, location.blockZ + z)
                if (block.type in replaceable) {
                    // A container that is on the replace list is left as it is rather than emptied onto the ground
                    if (block.getState(false) is Container) continue
                    block.breakNaturally()
                    block.type = Material.COBBLESTONE
                }
            }
        }
    }

    /** The platform_replace_blocks list as materials. Worked out again only when the config's list changes. */
    private fun platformBlocks(): Set<Material> {
        val raw = configService.getPlatformReplaceBlocks()
        val cached = platformCache
        if (cached != null && cached.raw == raw) return cached.materials
        val materials = EnumSet.noneOf(Material::class.java)
        raw.forEach { name -> runCatching { Material.valueOf(name) }.getOrNull()?.let { materials.add(it) } }
        platformCache = PlatformBlocks(raw, materials)
        return materials
    }

    private class PlatformBlocks(val raw: Set<String>, val materials: Set<Material>)

    @Volatile
    private var platformCache: PlatformBlocks? = null

    private companion object {
        /** How far from the player (in blocks) a leashed mob is looked for. A lead snaps at about 10. */
        const val LEASH_SEARCH = 16.0

        /** Passable blocks that still hurt or hinder someone standing in them, so they are cleared. */
        val HAZARDS: Set<Material> = setOf(
            Material.FIRE, Material.SOUL_FIRE, Material.SWEET_BERRY_BUSH, Material.COBWEB,
            Material.WITHER_ROSE, Material.POWDER_SNOW, Material.CAMPFIRE, Material.SOUL_CAMPFIRE
        )
    }
}
