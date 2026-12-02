package dev.mizarc.waystonewarps.application.services

import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType

/**
 * The teleport cost settings that apply to teleporting to one world. Every value comes from that world's own section
 * of the config if it has one, and from the default settings otherwise.
 */
data class TeleportCostSettings(
    val enabled: Boolean,
    val type: CostType,
    val item: String,
    val itemModel: String,
    val amount: Double,
    val distanceScaling: Boolean,
    val min: Int,
    val max: Int,
    val scaleDistance: Double
)
