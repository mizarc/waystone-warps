package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.teleport.LogPlayerMovement
import dev.mizarc.waystonewarps.application.services.ConfigService
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Cancels a teleport that is still counting down when the player is hurt, if `teleport_cancel_on_damage` is on. */
class PlayerDamageListener(private val configService: ConfigService): Listener, KoinComponent {
    private val logPlayerMovement: LogPlayerMovement by inject()

    @EventHandler(ignoreCancelled = true)
    fun onPlayerDamage(event: EntityDamageEvent) {
        if (!configService.isTeleportCancelOnDamage()) return
        val player = event.entity as? Player ?: return
        if (event.finalDamage <= 0.0) return
        // Does nothing unless the player has a teleport waiting; the same path cancels it as for movement
        logPlayerMovement.execute(player.uniqueId)
    }
}
