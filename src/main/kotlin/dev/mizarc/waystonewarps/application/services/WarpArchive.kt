package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.discoveries.DiscoveryRepository
import dev.mizarc.waystonewarps.domain.trash.ArchivedCoOwner
import dev.mizarc.waystonewarps.domain.trash.ArchivedDiscovery
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.domain.trash.DeletedWarpRepository
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.whitelist.WhitelistRepository
import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * Puts a waystone that is about to be deleted into the trash, with its co-owners, whitelist and discoveries, so an
 * admin can restore it. Deleting actions call [archive] BEFORE they clear those lists. [retentionDays] is the
 * number of days an entry is kept; -1 keeps it for ever (the default), and 0 keeps nothing, which is how the plugin
 * behaved before the trash existed.
 *
 * [retentionDays] is read for every call, so `soft_delete_days` applies without a restart. The whitelist the plugin
 * uses also lists co-owners, so they are taken out of the archived whitelist (they are archived as co-owners).
 */
class WarpArchive(
    private val repository: DeletedWarpRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val whitelistRepository: WhitelistRepository,
    private val discoveryRepository: DiscoveryRepository,
    private val retentionDays: () -> Int,
    private val clock: () -> Instant = Instant::now
) {
    /** True when deleted waystones are being kept. */
    fun isOn(): Boolean = retentionDays() != 0

    /**
     * Keeps a copy of [warp] and what hangs on it. Never throws: a failure to keep it must not stop the deletion,
     * which the caller has already decided on. Returns whether it was kept.
     */
    fun archive(warp: Warp, actorId: UUID?, reason: DeleteReason): Boolean {
        if (!isOn()) return false
        return try {
            val coOwnerIds = coOwnerRepository.coOwnersOf(warp.id)
            val coOwners = coOwnerIds.map { ArchivedCoOwner(it, coOwnerRepository.permissionsOf(warp.id, it)) }
            val discoveries = discoveryRepository.getByWarp(warp.id).map {
                ArchivedDiscovery(it.playerId, it.discoveredTime, it.lastVisitedTime, it.isFavourite)
            }
            repository.add(
                DeletedWarp(warp.copy(), clock(), actorId, reason, coOwners,
                    whitelistRepository.getByWarp(warp.id).filter { it !in coOwnerIds }, discoveries)
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Deletes the entries older than the retention time. Returns how many went. Does nothing while it is -1 or 0. */
    fun purgeExpired(): Int {
        val days = retentionDays()
        if (days <= 0) return 0
        return repository.purgeOlderThan(clock().minus(Duration.ofDays(days.toLong())))
    }
}
