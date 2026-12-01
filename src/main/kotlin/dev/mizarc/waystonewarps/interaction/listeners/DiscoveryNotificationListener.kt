package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.api.events.WarpDiscoverEvent
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerRepository
import dev.mizarc.waystonewarps.domain.notifications.DiscoveryNotificationRepository
import dev.mizarc.waystonewarps.domain.warps.WarpRepository
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/**
 * Tells owners and co-owners when somebody discovers one of their waystones.
 *
 * A player is only told when they have notifications switched on for that waystone, and then the way they are told
 * (chat, action bar, both, or not at all) follows their personal notification mode.
 */
class DiscoveryNotificationListener(
    private val discoveryNotificationRepository: DiscoveryNotificationRepository,
    private val coOwnerRepository: CoOwnerRepository,
    private val warpRepository: WarpRepository,
    private val localizationProvider: LocalizationProvider
) : Listener {

    @EventHandler
    fun onWarpDiscovered(event: WarpDiscoverEvent) {
        val warp = warpRepository.getById(event.warpId) ?: return
        val discovererName = Bukkit.getOfflinePlayer(event.playerId).name ?: return

        val stakeholders = (listOf(warp.playerId) + coOwnerRepository.coOwnersOf(warp.id)).distinct()
        for (stakeholderId in stakeholders) {
            if (stakeholderId == event.playerId) continue
            if (!discoveryNotificationRepository.isEnabledFor(warp.id, stakeholderId)) continue

            val mode = discoveryNotificationRepository.getMode(stakeholderId)
            val online = Bukkit.getPlayer(stakeholderId) ?: continue
            val colour = PrimaryColourPalette.INFO.color

            if (mode.sendsChat) {
                val text = localizationProvider.get(
                    stakeholderId, LocalizationKeys.FEEDBACK_NOTIFICATION_DISCOVERED, discovererName, warp.name
                )
                online.sendMessage(Component.text(text).color(colour))
            }
            if (mode.sendsActionBar) {
                val text = localizationProvider.get(
                    stakeholderId, LocalizationKeys.FEEDBACK_NOTIFICATION_DISCOVERED_ACTIONBAR, discovererName, warp.name
                )
                online.sendActionBar(Component.text(text).color(colour))
            }
        }
    }
}
