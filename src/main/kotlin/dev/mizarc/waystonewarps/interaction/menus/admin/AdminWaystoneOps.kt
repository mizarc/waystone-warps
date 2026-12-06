package dev.mizarc.waystonewarps.interaction.menus.admin

import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.actions.administration.RestoreWarp
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.results.TransferWarpResult
import dev.mizarc.waystonewarps.application.services.PaymentService
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.utils.CostText
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.OfflinePlayer
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.UUID

/**
 * What the admin commands and the admin menus do to a waystone: go to it, delete it, give it away. Both front ends
 * use this one class, so a refund or a message is the same whichever way the admin got there. The checks of who may
 * do it stay with the caller (a command permission, or the node a menu button re-checks when it is clicked).
 */
class AdminWaystoneOps : KoinComponent {
    private val findWarps: FindWarps by inject()
    private val deleteWarp: DeleteWarp by inject()
    private val transferWarp: TransferWarp by inject()
    private val restoreWarp: RestoreWarp by inject()
    private val refundExtraWarpCost: RefundExtraWarpCost by inject()
    private val paymentService: PaymentService by inject()
    private val scheduler: SchedulerService by inject()
    private val localizationProvider: LocalizationProvider by inject()

    fun ownerName(playerId: UUID): String = Bukkit.getOfflinePlayer(playerId).name ?: "?"

    fun worldName(warp: Warp): String = Bukkit.getWorld(warp.worldId)?.name ?: warp.worldId.toString().take(8)

    /** The waystones the admin menu lists for [query] and [scope], measured from where [player] stands. */
    fun browse(player: Player, query: String, scope: FindWarps.BrowseScope): List<FindWarps.BrowseEntry> {
        val here = player.location
        val names = HashMap<UUID, String?>()
        return findWarps.browse(query, scope, WorldPoint(player.world.uid, here.x, here.y, here.z), FindWarps.NEAR_RADIUS) { id ->
            names.getOrPut(id) { Bukkit.getOfflinePlayer(id).name }
        }
    }

    /** Teleports [player] on top of the waystone, ignoring its lock, cost and cooldown. */
    fun teleport(player: Player, warp: Warp) {
        val world = Bukkit.getWorld(warp.worldId)
        if (world == null) {
            send(player, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TP_WORLD_MISSING)
            return
        }
        val here = player.location
        // The waystone is a lodestone with its base block below it, so standing on top is one block above the lodestone
        player.teleportAsync(Location(world, warp.position.x + 0.5, warp.position.y + 1.0, warp.position.z + 0.5, here.yaw, here.pitch))
        send(player, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_TP_SUCCESS, WarpNames.plain(warp.name))
    }

    /** Deletes the waystone and pays its owner back what it cost, the same way breaking it does. */
    fun delete(sender: CommandSender, warp: Warp) {
        val removed = deleteWarp.execute(warp.id, (sender as? Player)?.uniqueId) ?: return
        refundOwner(removed)
        send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_DELETE_SUCCESS,
            WarpNames.plain(removed.name), ownerName(removed.playerId))
    }

    /**
     * Puts a deleted waystone back and tells [sender] how it went. The spot is looked at first (unless [force]); when
     * something is built there, [onOccupied] gets the block's name instead of the message so a menu can ask "restore
     * anyway?". [afterwards] runs once the answer was given (not when [onOccupied] took over), on the sender's thread.
     */
    fun restore(sender: CommandSender, id: UUID, idLabel: String, force: Boolean,
                onOccupied: ((String) -> Unit)? = null, afterwards: () -> Unit = {}) {
        restoreWarp.executeChecked(id, (sender as? Player)?.uniqueId, force) { result ->
            onSenderThread(sender) {
                if (result is RestoreWarpResult.SpotOccupied && onOccupied != null) {
                    onOccupied(result.block)
                } else {
                    reportRestore(sender, result, idLabel)
                    afterwards()
                }
            }
        }
    }

    private fun reportRestore(sender: CommandSender, result: RestoreWarpResult, idLabel: String) {
        when (result) {
            is RestoreWarpResult.Success -> {
                send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_SUCCESS,
                    WarpNames.plain(result.warp.name), ownerName(result.warp.playerId))
                if (result.renamed) {
                    send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_RENAMED,
                        WarpNames.plain(result.warp.name))
                }
            }
            RestoreWarpResult.NotFound -> send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_NOT_FOUND, idLabel)
            RestoreWarpResult.WorldMissing -> send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_WORLD_MISSING)
            is RestoreWarpResult.PositionTaken -> send(sender, NamedTextColor.RED,
                LocalizationKeys.COMMAND_WAYSTONES_RESTORE_POSITION_TAKEN, WarpNames.plain(result.existing.name))
            is RestoreWarpResult.SpotOccupied -> send(sender, NamedTextColor.RED,
                LocalizationKeys.COMMAND_WAYSTONES_RESTORE_SPOT_OCCUPIED, result.block)
            RestoreWarpResult.Failed -> send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_FAILED)
        }
    }

    /** Runs [task] on the thread that owns [sender] (a player's own thread, or right here for the console). */
    fun onSenderThread(sender: CommandSender, task: () -> Unit) {
        if (sender is Player) scheduler.scheduleForPlayer(sender.uniqueId, 1) { task() } else task()
    }

    /**
     * Gives the waystone to [newOwner]. [typedName] is what the admin typed for the player and [idLabel] what to call
     * the waystone if it is gone by the time this runs; both only appear in messages.
     */
    fun transfer(sender: CommandSender, warp: Warp, newOwner: OfflinePlayer, typedName: String, idLabel: String) {
        val newOwnerName = newOwner.name ?: typedName
        when (val result = transferWarp.execute(warp.id, newOwner.uniqueId, (sender as? Player)?.uniqueId)) {
            is TransferWarpResult.Success -> {
                val plainName = WarpNames.plain(result.warp.name)
                send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_SUCCESS,
                    plainName, ownerName(result.previousOwnerId), newOwnerName)
                Bukkit.getPlayer(newOwner.uniqueId)?.let { target ->
                    send(target, NamedTextColor.GREEN, LocalizationKeys.FEEDBACK_WAYSTONE_TRANSFERRED_TO_YOU, plainName)
                }
            }
            TransferWarpResult.WarpNotFound ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_NOT_FOUND, idLabel)
            TransferWarpResult.SameOwner ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_SAME_OWNER)
            TransferWarpResult.NameTaken ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_NAME_TAKEN,
                    newOwnerName, WarpNames.plain(warp.name))
        }
    }

    /**
     * Pays the owner back what the waystone cost: an owner who is offline gets it when they next join, an online one
     * on their own thread.
     */
    private fun refundOwner(warp: Warp) {
        val ownerId = warp.playerId
        if (Bukkit.getPlayer(ownerId) == null) {
            refundExtraWarpCost.execute(ownerId, warp)
            return
        }
        scheduler.scheduleForPlayer(ownerId, 1, onRetired = { refundExtraWarpCost.execute(ownerId, warp) }) {
            refundExtraWarpCost.execute(ownerId, warp)?.let { cost ->
                Bukkit.getPlayer(ownerId)?.sendMessage(Component.text(localizationProvider.get(
                    ownerId,
                    LocalizationKeys.FEEDBACK_WAYSTONE_REFUNDED_REMOVED,
                    CostText.describe(cost, ownerId, localizationProvider, paymentService)
                ), NamedTextColor.GREEN))
            }
        }
    }

    fun text(sender: CommandSender, key: String, vararg args: Any?): String =
        if (sender is Player) localizationProvider.get(sender.uniqueId, key, *args)
        else localizationProvider.getConsole(key, *args)

    fun send(sender: CommandSender, color: NamedTextColor, key: String, vararg args: Any?) {
        sender.sendMessage(Component.text(text(sender, key, *args), color))
    }
}
