package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.PendingRefunds
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.utils.CostText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Pays out the refunds that were kept for a player while they were offline, such as the cost of an extra waystone
 * that an admin removed.
 */
class PendingRefundListener : Listener, KoinComponent {
    private val pendingRefunds: PendingRefunds by inject()
    private val paymentService: PaymentService by inject()
    private val localizationProvider: LocalizationProvider by inject()

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        val player = event.player
        val owed = pendingRefunds.take(player.uniqueId)
        if (owed.isEmpty()) return

        // Anything that can't be paid now goes back to waiting, so it is never lost
        val failed = mutableListOf<PaymentCost>()
        for (cost in owed) {
            try {
                paymentService.refund(player.uniqueId, cost)
                player.sendMessage(Component.text(localizationProvider.get(
                    player.uniqueId,
                    LocalizationKeys.FEEDBACK_WAYSTONE_REFUNDED_REMOVED,
                    CostText.describe(cost, player.uniqueId, localizationProvider, paymentService)
                )).color(TextColor.color(85, 255, 85)))
            } catch (e: Exception) {
                Logger.getLogger("WaystoneWarps").log(Level.SEVERE, "Could not pay a pending refund to ${player.name}", e)
                failed.add(cost)
            }
        }
        failed.forEach { pendingRefunds.add(player.uniqueId, it) }
    }
}
