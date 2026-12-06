package dev.mizarc.waystonewarps.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandCompletion
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Default
import co.aikar.commands.annotation.Description
import co.aikar.commands.annotation.Subcommand
import co.aikar.commands.annotation.Syntax
import dev.mizarc.waystonewarps.application.actions.administration.DeleteWarp
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.actions.administration.TransferWarp
import dev.mizarc.waystonewarps.application.actions.cost.RefundExtraWarpCost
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
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Admin tools for waystones: find them, go to one, delete one and give one to another player. Players have no
 * commands for any of this. A waystone is named by the start of its id (at least 4 characters), which the list
 * commands show and copy to the clipboard when clicked.
 */
@CommandAlias("waystonewarps|ww")
class WaystoneAdminCommand : BaseCommand(), KoinComponent {
    private val findWarps: FindWarps by inject()
    private val deleteWarp: DeleteWarp by inject()
    private val transferWarp: TransferWarp by inject()
    private val refundExtraWarpCost: RefundExtraWarpCost by inject()
    private val paymentService: PaymentService by inject()
    private val scheduler: SchedulerService by inject()
    private val localizationProvider: LocalizationProvider by inject()

    @Subcommand("waystones list")
    @CommandPermission("waystonewarps.admin.waystones.list")
    @CommandCompletion("@players")
    @Syntax("<player>")
    @Description("List the waystones a player owns")
    fun onList(sender: CommandSender, playerName: String) {
        val owner = Bukkit.getOfflinePlayerIfCached(playerName)
        if (owner == null) {
            send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_PLAYER_UNKNOWN, playerName)
            return
        }
        val warps = findWarps.byOwner(owner.uniqueId)
        if (warps.isEmpty()) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_NONE)
            return
        }
        send(sender, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_LIST_HEADER,
            owner.name ?: playerName, warps.size.toString())
        warps.forEach { sendEntry(sender, it) }
    }

    @Subcommand("waystones near")
    @CommandPermission("waystonewarps.admin.waystones.list")
    @Syntax("[radius]")
    @Description("List the waystones within some blocks of you in your world")
    fun onNear(player: Player, @Default("100") radius: Int) {
        val blocks = radius.coerceIn(1, 100_000)
        val here = player.location
        val found = findWarps.near(WorldPoint(player.world.uid, here.x, here.y, here.z), blocks.toDouble())
        if (found.isEmpty()) {
            send(player, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_NONE)
            return
        }
        send(player, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_NEAR_HEADER,
            blocks.toString(), found.size.toString())
        found.forEach { sendEntry(player, it.first) }
    }

    @Subcommand("waystones tp")
    @CommandPermission("waystonewarps.admin.waystones.teleport")
    @Syntax("<id>")
    @Description("Teleport yourself to a waystone, ignoring its lock, cost and cooldown")
    fun onTeleport(player: Player, idText: String) {
        val warp = resolve(player, idText) ?: return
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

    @Subcommand("waystones delete")
    @CommandPermission("waystonewarps.admin.waystones.delete")
    @Syntax("<id>")
    @Description("Delete a waystone. The owner is refunded what it cost, if refunds are on")
    fun onDelete(sender: CommandSender, idText: String) {
        val warp = resolve(sender, idText) ?: return
        val removed = deleteWarp.execute(warp.id) ?: return
        refundOwner(removed)
        send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_DELETE_SUCCESS,
            WarpNames.plain(removed.name), nameOf(removed.playerId))
    }

    @Subcommand("waystones transfer")
    @CommandPermission("waystonewarps.admin.waystones.transfer")
    @CommandCompletion("@nothing @players")
    @Syntax("<id> <player>")
    @Description("Give a waystone to another player. Nothing is refunded to the old owner")
    fun onTransfer(sender: CommandSender, idText: String, playerName: String) {
        val warp = resolve(sender, idText) ?: return
        val newOwner = Bukkit.getOfflinePlayerIfCached(playerName)
        if (newOwner == null) {
            send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_PLAYER_UNKNOWN, playerName)
            return
        }
        val newOwnerName = newOwner.name ?: playerName
        when (val result = transferWarp.execute(warp.id, newOwner.uniqueId)) {
            is TransferWarpResult.Success -> {
                val plainName = WarpNames.plain(result.warp.name)
                send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_SUCCESS,
                    plainName, nameOf(result.previousOwnerId), newOwnerName)
                Bukkit.getPlayer(newOwner.uniqueId)?.let { target ->
                    send(target, NamedTextColor.GREEN, LocalizationKeys.FEEDBACK_WAYSTONE_TRANSFERRED_TO_YOU, plainName)
                }
            }
            TransferWarpResult.WarpNotFound ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_NOT_FOUND, idText)
            TransferWarpResult.SameOwner ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_SAME_OWNER)
            TransferWarpResult.NameTaken ->
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TRANSFER_NAME_TAKEN,
                    newOwnerName, WarpNames.plain(warp.name))
        }
    }

    /** The waystone the typed start of an id points to. Says what is wrong and returns null when it is not exactly one. */
    private fun resolve(sender: CommandSender, typed: String): Warp? {
        return when (val match = findWarps.byIdPrefix(typed)) {
            is FindWarps.IdMatch.Found -> match.warp
            FindWarps.IdMatch.None -> {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_NOT_FOUND, typed)
                null
            }
            is FindWarps.IdMatch.Ambiguous -> {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_AMBIGUOUS, typed)
                null
            }
        }
    }

    /**
     * Pays the owner back what the waystone cost, the same way breaking it does: an owner who is offline gets it
     * when they next join, an online one on their own thread.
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

    private fun sendEntry(sender: CommandSender, warp: Warp) {
        val worldName = Bukkit.getWorld(warp.worldId)?.name ?: warp.worldId.toString().take(8)
        val line = text(
            sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY,
            warp.id.toString().take(8), WarpNames.plain(warp.name), worldName,
            warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString(),
            nameOf(warp.playerId)
        )
        var message: Component = Component.text(line, NamedTextColor.GRAY)
        if (sender is Player) {
            message = message
                .clickEvent(ClickEvent.copyToClipboard(warp.id.toString()))
                .hoverEvent(HoverEvent.showText(
                    Component.text(text(sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY_HOVER), NamedTextColor.GREEN)))
        }
        sender.sendMessage(message)
    }

    private fun nameOf(playerId: java.util.UUID): String = Bukkit.getOfflinePlayer(playerId).name ?: "?"

    private fun text(sender: CommandSender, key: String, vararg args: Any?): String =
        if (sender is Player) localizationProvider.get(sender.uniqueId, key, *args)
        else localizationProvider.getConsole(key, *args)

    private fun send(sender: CommandSender, color: NamedTextColor, key: String, vararg args: Any?) {
        sender.sendMessage(Component.text(text(sender, key, *args), color))
    }
}
