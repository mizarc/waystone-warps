package dev.mizarc.waystonewarps.application.actions.notifications

import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import java.util.UUID

/**
 * Moves a player to the next notification mode (both, action bar, chat, muted) and returns it.
 * This never changes any waystone's own notification switch.
 */
class CycleNotificationMode(private val discoveryNotificationRepository: DiscoveryNotificationRepository) {
    fun execute(playerId: UUID): NotificationMode {
        val next = discoveryNotificationRepository.getMode(playerId).next()
        discoveryNotificationRepository.setMode(playerId, next)
        return next
    }
}
