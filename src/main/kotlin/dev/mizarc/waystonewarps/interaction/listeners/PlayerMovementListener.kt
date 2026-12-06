package dev.mizarc.waystonewarps.interaction.listeners

import dev.mizarc.waystonewarps.application.actions.teleport.LogPlayerMovement
import dev.mizarc.waystonewarps.domain.positioning.BlockMove
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerMoveEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.event.vehicle.VehicleMoveEvent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Tells the teleport timer that a player has moved. Walking is not the only way to leave a spot: a rider is carried by
 * a vehicle (which sends no player move event) and a player can be teleported away by something else.
 */
class PlayerMovementListener: Listener, KoinComponent {
    private val logPlayerMovement: LogPlayerMovement by inject()

    @EventHandler
    fun onPlayerMove(event: PlayerMoveEvent) {
        val from = event.from
        val to = event.to

        // Check if the player has moved from one block to another
        if (from.blockX != to.blockX || from.blockY != to.blockY || from.blockZ != to.blockZ) {
            logPlayerMovement.execute(event.player.uniqueId)
        }
    }

    // Ender pearls, other plugins and commands. The plugin's own teleport is not affected, because the timer has
    // stopped watching the player by the time it moves them.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerTeleport(event: PlayerTeleportEvent) {
        val from = event.from
        val to = event.to
        if (from.world != to.world || BlockMove.changed(from.x, from.y, from.z, to.x, to.y, to.z)) {
            logPlayerMovement.execute(event.player.uniqueId)
        }
    }

    // A boat, minecart, horse or anything else with the player on it. Checked in the cheap order: block first,
    // then who is riding.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onVehicleMove(event: VehicleMoveEvent) {
        val from = event.from
        val to = event.to
        if (!BlockMove.changed(from.x, from.y, from.z, to.x, to.y, to.z)) return
        logRiders(event.vehicle)
    }

    // Riders can be stacked (a player on a horse on a boat), so every level is checked
    private fun logRiders(vehicle: Entity) {
        for (passenger in vehicle.passengers) {
            if (passenger is Player) logPlayerMovement.execute(passenger.uniqueId)
            logRiders(passenger)
        }
    }
}
