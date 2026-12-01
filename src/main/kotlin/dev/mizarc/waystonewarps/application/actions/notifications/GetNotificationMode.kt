package dev.mizarc.waystonewarps.application.actions.notifications

import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.notifications.NotificationMode
import java.util.UUID

class GetNotificationMode(private val discoveryNotificationRepository: DiscoveryNotificationRepository) {
    fun execute(playerId: UUID): NotificationMode = discoveryNotificationRepository.getMode(playerId)
}
