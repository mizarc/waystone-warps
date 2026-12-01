package dev.mizarc.waystonewarps.domain.notifications

import java.util.UUID

/**
 * Stores discovery notification preferences.
 *
 * There are two independent layers: a per-waystone switch (opt-in, one per owner or co-owner) and a per-player
 * [NotificationMode] that decides how, or whether, that player is told at all.
 */
interface DiscoveryNotificationRepository {
    fun isEnabledFor(warpId: UUID, playerId: UUID): Boolean
    fun setEnabled(warpId: UUID, playerId: UUID, enabled: Boolean)
    fun clearWarp(warpId: UUID)

    fun getMode(playerId: UUID): NotificationMode
    fun setMode(playerId: UUID, mode: NotificationMode)
}
