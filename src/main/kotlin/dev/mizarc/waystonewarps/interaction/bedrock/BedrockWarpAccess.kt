package dev.mizarc.waystonewarps.interaction.bedrock

import dev.mizarc.waystonewarps.application.actions.teleport.TeleportPlayer
import dev.mizarc.waystonewarps.application.actions.whitelist.GetWhitelistedPlayers
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.TeleportationService
import dev.mizarc.waystonewarps.application.services.WorldGroupService
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpAccess
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
import net.kyori.adventure.translation.GlobalTranslator
import org.bukkit.Material
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Whether a player can currently use a warp, and if not, why.
 */
internal class WarpUsability(
    val hasTeleportPermission: Boolean,
    val hasWorldAccess: Boolean,
    val isLocked: Boolean
) {
    val canTeleport: Boolean get() = hasTeleportPermission && hasWorldAccess && !isLocked
}

/**
 * Access checks and teleporting shared by the Bedrock warp menus. This mirrors what the Java warp menu does
 * so both editions follow exactly the same rules.
 */
internal class BedrockWarpAccess(
    private val player: Player,
    private val localizationProvider: LocalizationProvider
) : KoinComponent {
    private val getWhitelistedPlayers: GetWhitelistedPlayers by inject()
    private val teleportPlayer: TeleportPlayer by inject()
    private val teleportationService: TeleportationService by inject()
    private val configService: ConfigService by inject()
    private val worldGroupService: WorldGroupService? by inject()

    fun check(warp: Warp): WarpUsability {
        val hasTeleportPermission = player.hasPermission("waystonewarps.teleport")
        val isDifferentWorld = warp.worldId != player.world.uid
        val hasInterworldPermission = !isDifferentWorld || player.hasPermission("waystonewarps.teleport.interworld")
        val hasIntergroupPermission = hasInterworldPermission || (
                player.hasPermission("waystonewarps.teleport.interworldgroup") &&
                        worldGroupService != null &&
                        worldGroupService!!.inSameGroup(warp.worldId, player.world.uid)
                )

        val isLocked = warp.accessLevel == WarpAccess.PRIVATE &&
                !getWhitelistedPlayers.execute(warp.id).contains(player.uniqueId) &&
                player.uniqueId != warp.playerId &&
                !player.hasPermission("waystonewarps.bypass.private_access")

        return WarpUsability(
            hasTeleportPermission = hasTeleportPermission,
            hasWorldAccess = hasInterworldPermission || hasIntergroupPermission,
            isLocked = isLocked
        )
    }

    /**
     * The reason a warp can't be used, or null if it can.
     */
    fun unusableReason(usability: WarpUsability): String? {
        return when {
            usability.canTeleport -> null
            !usability.hasTeleportPermission -> localizationProvider.get(
                player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_TELEPORT_PERMISSION
            )
            !usability.hasWorldAccess -> localizationProvider.get(
                player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_NO_INTERWORLD_PERMISSION
            )
            else -> localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_LOCKED)
        }
    }

    /**
     * "Teleport cost: 1 Ender Pearl(s)" when teleporting costs items, otherwise null.
     */
    fun costLine(warp: Warp): String? {
        val settings = configService.getTeleportCostSettings(org.bukkit.Bukkit.getWorld(warp.worldId)?.name)
        if (!settings.enabled || settings.type != CostType.ITEM) return null
        val cost = teleportationService.calculateCost(player.uniqueId, warp)
        if (cost <= 0) return null

        val costMaterial = Material.getMaterial(settings.item.uppercase()) ?: return null
        val translated = GlobalTranslator.render(Component.translatable(costMaterial.translationKey()), player.locale())
        val itemName = LegacyComponentSerializer.legacySection().serialize(translated)
        return localizationProvider.get(player.uniqueId, LocalizationKeys.MENU_WARP_ITEM_WARP_LORE_COST, cost, itemName)
    }

    /**
     * "world: x, y, z" (or just the coordinates when world names are turned off).
     */
    fun locationText(warp: Warp): String {
        val world = org.bukkit.Bukkit.getWorld(warp.worldId)
            ?: return "Location not found"
        val coordinates = "${warp.position.x}, ${warp.position.y}, ${warp.position.z}"
        return if (configService.worldNameEnabled()) "${world.name}: $coordinates" else coordinates
    }

    /**
     * Starts a teleport and reports progress on the action bar, exactly like the Java warp menu does.
     */
    fun teleport(warp: Warp) {
        fun actionBar(key: String, colour: PrimaryColourPalette, vararg args: Any?) {
            player.sendActionBar(
                Component.text(localizationProvider.get(player.uniqueId, key, *args)).color(colour.color)
            )
        }

        teleportPlayer.execute(
            player.uniqueId, warp,
            onPending = { actionBar(LocalizationKeys.FEEDBACK_TELEPORT_PENDING, PrimaryColourPalette.INFO, warp.name) },
            onSuccess = { actionBar(LocalizationKeys.FEEDBACK_TELEPORT_SUCCESS, PrimaryColourPalette.SUCCESS, warp.name) },
            onFailure = { actionBar(LocalizationKeys.FEEDBACK_TELEPORT_FAILED, PrimaryColourPalette.FAILED) },
            onInsufficientFunds = {
                actionBar(LocalizationKeys.FEEDBACK_TELEPORT_INSUFFICIENT_FUNDS, PrimaryColourPalette.CANCELLED)
            },
            onWorldNotFound = {
                actionBar(LocalizationKeys.FEEDBACK_TELEPORT_WORLD_NOT_FOUND, PrimaryColourPalette.FAILED)
            },
            onLocked = { actionBar(LocalizationKeys.FEEDBACK_TELEPORT_LOCKED, PrimaryColourPalette.CANCELLED) },
            onCanceled = { actionBar(LocalizationKeys.FEEDBACK_TELEPORT_CANCELLED, PrimaryColourPalette.CANCELLED) },
            onPermissionDenied = {
                actionBar(LocalizationKeys.FEEDBACK_TELEPORT_NO_PERMISSION, PrimaryColourPalette.CANCELLED)
            },
            onInterworldPermissionDenied = {
                actionBar(LocalizationKeys.FEEDBACK_TELEPORT_NO_INTERWORLD_PERMISSION, PrimaryColourPalette.CANCELLED)
            },
            onCooldown = { secondsRemaining ->
                actionBar(LocalizationKeys.FEEDBACK_TELEPORT_ON_COOLDOWN, PrimaryColourPalette.CANCELLED, secondsRemaining)
            }
        )
    }
}
