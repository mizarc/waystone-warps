package dev.mizarc.waystonewarps.application.actions.notifications

import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import java.util.UUID

/**
 * Switches discovery notifications on or off for one waystone, for one player.
 */
class ToggleDiscoveryNotification(private val discoveryNotificationRepository: DiscoveryNotificationRepository) {
    /** @return true if notifications for that waystone are now on. */
    fun execute(warpId: UUID, playerId: UUID): Boolean {
        val nowEnabled = !discoveryNotificationRepository.isEnabledFor(warpId, playerId)
        discoveryNotificationRepository.setEnabled(warpId, playerId, nowEnabled)
        return nowEnabled
    }
}
