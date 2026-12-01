package dev.mizarc.waystonewarps.application.actions.notifications

import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import java.util.UUID

class IsDiscoveryNotificationEnabled(private val discoveryNotificationRepository: DiscoveryNotificationRepository) {
    fun execute(warpId: UUID, playerId: UUID): Boolean = discoveryNotificationRepository.isEnabledFor(warpId, playerId)
}
