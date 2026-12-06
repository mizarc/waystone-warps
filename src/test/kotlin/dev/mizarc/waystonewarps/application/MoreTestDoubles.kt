package dev.mizarc.waystonewarps.application

import dev.mizarc.waystonewarps.application.results.TeleportResult
import dev.mizarc.waystonewarps.application.services.PlayerCountdownService
import dev.mizarc.waystonewarps.application.services.PlayerParticleService
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.whitelist.Whitelist
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import dev.mizarc.waystonewarps.domain.world.WorldService
import java.util.UUID

/** More in-memory stand-ins (permissions, teleporting, worlds). See TestDoubles.kt for the core ones. */

class TestCoOwners : CoOwnerRepository {
    val granted = LinkedHashSet<Pair<UUID, UUID>>()  // (warpId, playerId)
    override fun isCoOwner(warpId: UUID, playerId: UUID) = (warpId to playerId) in granted
    override fun coOwnersOf(warpId: UUID) = granted.filter { it.first == warpId }.map { it.second }
    override fun warpsCoOwnedBy(playerId: UUID) = granted.filter { it.second == playerId }.map { it.first }
    override fun grant(warpId: UUID, playerId: UUID) { granted += warpId to playerId }
    override fun revoke(warpId: UUID, playerId: UUID) { granted -= warpId to playerId; permissions -= warpId to playerId }
    override fun revokeAll(warpId: UUID) { granted.removeAll { it.first == warpId }; permissions.keys.removeAll { it.first == warpId } }

    /** What each co-owner was restricted to; a co-owner with no entry here has everything. */
    val permissions = HashMap<Pair<UUID, UUID>, CoOwnerPermissions>()
    override fun permissionsOf(warpId: UUID, playerId: UUID) =
        if (isCoOwner(warpId, playerId)) permissions[warpId to playerId] ?: CoOwnerPermissions.ALL else CoOwnerPermissions.NONE
    override fun setPermissions(warpId: UUID, playerId: UUID, permissions: CoOwnerPermissions) {
        if (isCoOwner(warpId, playerId)) this.permissions[warpId to playerId] = permissions
    }
}

class TestWhitelists : WhitelistRepository {
    val entries = LinkedHashSet<Pair<UUID, UUID>>()  // (warpId, playerId)
    override fun isWhitelisted(warpId: UUID, playerId: UUID) = (warpId to playerId) in entries
    override fun getByWarp(warpId: UUID) = entries.filter { it.first == warpId }.map { it.second }
    override fun getByPlayer(playerId: UUID) = entries.filter { it.second == playerId }.map { it.first }
    override fun add(whitelist: Whitelist) { entries += whitelist.warpId to whitelist.playerId }
    override fun remove(warpId: UUID, playerId: UUID) { entries -= warpId to playerId }
    override fun removeByWarp(warpId: UUID) { entries.removeAll { it.first == warpId } }
}

class TestNotifications : DiscoveryNotificationRepository {
    val enabled = LinkedHashSet<Pair<UUID, UUID>>()
    val clearedWarps = mutableListOf<UUID>()
    private val modes = HashMap<UUID, NotificationMode>()
    override fun isEnabledFor(warpId: UUID, playerId: UUID) = (warpId to playerId) in enabled
    override fun setEnabled(warpId: UUID, playerId: UUID, enabled: Boolean) {
        if (enabled) this.enabled += warpId to playerId else this.enabled -= warpId to playerId
    }
    override fun clearWarp(warpId: UUID) { clearedWarps += warpId; enabled.removeAll { it.first == warpId } }
    override fun getMode(playerId: UUID) = modes[playerId] ?: NotificationMode.BOTH
    override fun setMode(playerId: UUID, mode: NotificationMode) { modes[playerId] = mode }
}

class TestWorlds(var invalid: Set<UUID> = emptySet()) : WorldService {
    override fun isWorldInvalid(worldId: UUID) = worldId in invalid
    override fun isWorldInvalid(worldName: String) = false
}

class TestPlayerFx : PlayerParticleService, PlayerCountdownService {
    val calls = mutableListOf<String>()
    override fun spawnPreParticles(playerId: UUID) { calls += "pre" }
    override fun spawnPostParticles(playerId: UUID) { calls += "post" }
    override fun removeParticles(playerId: UUID) { calls += "removeParticles" }
    override fun startCountdown(playerId: UUID, warp: Warp) { calls += "startCountdown" }
    override fun cancelCountdown(playerId: UUID) { calls += "cancelCountdown" }
}

/** Instant teleports answer with [result]; delayed ones hand their callbacks back so a test can fire any of them. */
class TestTeleportation : TeleportationService {
    var result = TeleportResult.SUCCESS
    val teleported = mutableListOf<Warp>()
    var delaySeconds: Int? = null
    var onSuccess: () -> Unit = {}
    var onPending: () -> Unit = {}
    var onCooldown: (Int) -> Unit = {}
    /** The six-plus failure callbacks, by name. */
    val failures = LinkedHashMap<String, () -> Unit>()

    override fun teleportPlayer(playerId: UUID, warp: Warp): TeleportResult { teleported += warp; return result }
    override fun scheduleDelayedTeleport(
        playerId: UUID, warp: Warp, delaySeconds: Int, onSuccess: () -> Unit, onPending: () -> Unit,
        onInsufficientFunds: () -> Unit, onCanceled: () -> Unit, onWorldNotFound: () -> Unit, onLocked: () -> Unit,
        onFailure: () -> Unit, onPermissionDenied: () -> Unit, onInterworldPermissionDenied: () -> Unit,
        onCooldown: (secondsRemaining: Int) -> Unit
    ) {
        this.delaySeconds = delaySeconds
        this.onSuccess = onSuccess
        this.onPending = onPending
        this.onCooldown = onCooldown
        failures["insufficientFunds"] = onInsufficientFunds
        failures["canceled"] = onCanceled
        failures["worldNotFound"] = onWorldNotFound
        failures["locked"] = onLocked
        failures["failure"] = onFailure
        failures["permissionDenied"] = onPermissionDenied
        failures["interworldPermissionDenied"] = onInterworldPermissionDenied
    }
    override fun cancelPendingTeleport(playerId: UUID) = Result.success(Unit)
    override fun calculateCost(playerId: UUID, warp: Warp) = 0
}
