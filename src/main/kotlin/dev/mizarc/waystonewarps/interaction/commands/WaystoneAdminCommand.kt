package dev.mizarc.waystonewarps.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandCompletion
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Default
import co.aikar.commands.annotation.Description
import co.aikar.commands.annotation.Optional
import co.aikar.commands.annotation.Subcommand
import co.aikar.commands.annotation.Syntax
import dev.mizarc.waystonewarps.application.actions.administration.FindDeletedWarps
import dev.mizarc.waystonewarps.application.actions.administration.FindWarps
import dev.mizarc.waystonewarps.application.actions.administration.RestoreWarp
import dev.mizarc.waystonewarps.application.results.RestoreWarpResult
import dev.mizarc.waystonewarps.application.services.ConfigService
import dev.mizarc.waystonewarps.application.services.ServerStatus
import dev.mizarc.waystonewarps.application.services.TrashNotice
import dev.mizarc.waystonewarps.application.services.scheduling.SchedulerService
import dev.mizarc.waystonewarps.domain.inactive.InactiveWarps
import dev.mizarc.waystonewarps.infrastructure.services.AuditSearchRunner
import dev.mizarc.waystonewarps.infrastructure.services.InactiveCleanupRunner
import java.time.Instant
import dev.mizarc.waystonewarps.domain.trash.DeleteReason
import dev.mizarc.waystonewarps.domain.trash.DeletedWarp
import dev.mizarc.waystonewarps.application.services.AuditLog
import dev.mizarc.waystonewarps.domain.audit.AuditEntry
import dev.mizarc.waystonewarps.domain.audit.AuditFilter
import dev.mizarc.waystonewarps.domain.positioning.WorldPoint
import dev.mizarc.waystonewarps.domain.warps.Warp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.menus.MenuNavigator
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminWaystoneOps
import dev.mizarc.waystonewarps.interaction.menus.admin.AdminWaystonesMenu
import dev.mizarc.waystonewarps.interaction.utils.StatusReport
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Admin tools for waystones: find them, go to one, delete one and give one to another player. Players have no
 * commands for any of this. A waystone is named by the start of its id (at least 4 characters), which the list
 * commands show and copy to the clipboard when clicked. `/ww waystones menu` opens the same tools as a menu. What
 * teleporting, deleting and transferring do is in [AdminWaystoneOps], shared with that menu.
 */
@CommandAlias("waystonewarps|ww")
class WaystoneAdminCommand : BaseCommand(), KoinComponent {
    private val findWarps: FindWarps by inject()
    private val auditLog: AuditLog by inject()
    private val findDeletedWarps: FindDeletedWarps by inject()
    private val configService: ConfigService by inject()
    private val trashNotice: TrashNotice by inject()
    private val inactiveRunner: InactiveCleanupRunner by inject()
    private val auditSearch: AuditSearchRunner by inject()
    private val serverStatus: ServerStatus by inject()
    private val schedulerService: SchedulerService by inject()
    private val localizationProvider: LocalizationProvider by inject()
    private val ops = AdminWaystoneOps()

    @Subcommand("waystones menu")
    @CommandPermission("waystonewarps.admin.waystones.list")
    @Description("Browse every waystone in a menu: teleport, transfer or delete from there")
    fun onMenu(player: Player) {
        val menuNavigator = MenuNavigator(player)
        menuNavigator.openMenu(AdminWaystonesMenu(player, menuNavigator, localizationProvider))
    }

    @Subcommand("waystones status")
    @CommandPermission("waystonewarps.admin.waystones.list")
    @Description("Show how the database, the write queue, usage counters, backups and integrations are doing")
    fun onStatus(sender: CommandSender) {
        send(sender, NamedTextColor.GOLD, LocalizationKeys.STATUS_TITLE)
        val lines = StatusReport.lines(serverStatus.snapshot()) { key, args -> ops.text(sender, key, *args.toTypedArray()) }
        lines.forEach { sender.sendMessage(Component.text(it, NamedTextColor.GRAY)) }
    }

    @Subcommand("waystones log")
    @CommandPermission("waystonewarps.admin.waystones.log")
    @CommandCompletion("@players")
    @Syntax("[player|id] [count]")
    @Description("Read the audit log: everything, what a player did or owned, or the history of one waystone")
    fun onLog(sender: CommandSender, @Optional target: String?, @Default("20") count: Int) {
        var typed = target?.trim().orEmpty()
        var limit = count
        // "/ww waystones log 50" means the newest 50 entries
        if (typed.isNotEmpty() && typed.length <= 3 && typed.all { it.isDigit() }) {
            limit = typed.toInt()
            typed = ""
        }
        limit = limit.coerceIn(1, 200)

        val filter: AuditFilter
        val label: String
        if (typed.isEmpty()) {
            filter = AuditFilter.ALL
            label = "*"
        } else {
            val idFilter = AuditFilter.byIdPrefix(typed)
            val player = Bukkit.getOfflinePlayerIfCached(typed)
            if (idFilter != null && auditLog.search(idFilter, 1).isNotEmpty()) {
                filter = idFilter
                label = typed
            } else if (player != null) {
                filter = AuditFilter(playerId = player.uniqueId)
                label = player.name ?: typed
            } else if (idFilter != null) {
                // Not a known player either: the id may only appear in entries older than the ones in memory
                filter = idFilter
                label = typed
            } else {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_PLAYER_UNKNOWN, typed)
                return
            }
        }

        val shown = auditLog.search(filter, limit)
        if (shown.isNotEmpty()) reportLog(sender, label, shown)
        if (shown.size >= limit) return
        // The memory holds fewer entries than asked for, so older ones may be in the database. They are read off the
        // main thread and the answer arrives later, on the thread of whoever asked
        auditSearch.older(filter, limit - shown.size) { older ->
            if (sender is Player) {
                schedulerService.scheduleForPlayer(sender.uniqueId, 1) { reportOlder(sender, label, shown.isEmpty(), older) }
            } else {
                reportOlder(sender, label, shown.isEmpty(), older)
            }
        }
    }

    private fun reportLog(sender: CommandSender, label: String, entries: List<AuditEntry>) {
        send(sender, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_LOG_HEADER, label, entries.size.toString())
        printEntries(sender, entries)
    }

    /** The answer to the database read: [older] is null when it failed. [nothingBefore] is true when memory had no hit. */
    private fun reportOlder(sender: CommandSender, label: String, nothingBefore: Boolean, older: List<AuditEntry>?) {
        when {
            older == null -> send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_LOG_OLDER_FAILED)
            older.isEmpty() -> if (nothingBefore) send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_LOG_NONE)
            nothingBefore -> reportLog(sender, label, older)
            else -> {
                send(sender, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_LOG_OLDER, older.size.toString())
                printEntries(sender, older)
            }
        }
    }

    private fun printEntries(sender: CommandSender, entries: List<AuditEntry>) {
        val server = ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_LOG_SERVER)
        entries.forEach { entry ->
            val actor = entry.actorId?.let { ops.ownerName(it) } ?: server
            val line = ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_LOG_ENTRY,
                logTime.format(entry.time), entry.action.name, entry.warpId.toString().take(8), entry.warpName,
                entry.location, actor, entry.details)
            sender.sendMessage(Component.text(line, NamedTextColor.GRAY))
        }
    }

    private val logTime: java.time.format.DateTimeFormatter =
        java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(java.time.ZoneId.systemDefault())

    @Subcommand("waystones trash")
    @CommandPermission("waystonewarps.admin.waystones.restore")
    @CommandCompletion("@players")
    @Syntax("[player]")
    @Description("List the deleted waystones that can still be restored, all of them or those of one player")
    fun onTrash(sender: CommandSender, @Optional playerName: String?) {
        val typed = playerName?.trim().orEmpty()
        val entries: List<DeletedWarp>
        val label: String
        if (typed.isEmpty()) {
            entries = findDeletedWarps.all()
            label = "*"
        } else {
            val owner = Bukkit.getOfflinePlayerIfCached(typed)
            if (owner == null) {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_PLAYER_UNKNOWN, typed)
                return
            }
            entries = findDeletedWarps.byOwner(owner.uniqueId)
            label = owner.name ?: typed
        }
        if (configService.getSoftDeleteDays() == 0) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_TRASH_DISABLED)
        }
        if (entries.isEmpty()) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_TRASH_NONE)
            return
        }
        send(sender, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_TRASH_HEADER, label, entries.size.toString())
        val server = ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_TRASH_SERVER)
        entries.take(TRASH_PAGE).forEach { entry ->
            val warp = entry.warp
            val line = ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_TRASH_ENTRY,
                warp.id.toString().take(8), WarpNames.plain(warp.name), ops.worldName(warp),
                warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString(),
                ops.ownerName(warp.playerId), logTime.format(entry.deletedAt),
                entry.deletedBy?.let { ops.ownerName(it) } ?: server, ops.text(sender, reasonKey(entry.reason)))
            var message: Component = Component.text(line, NamedTextColor.GRAY)
            if (sender is Player) {
                message = message
                    .clickEvent(ClickEvent.copyToClipboard(warp.id.toString()))
                    .hoverEvent(HoverEvent.showText(
                        Component.text(ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY_HOVER), NamedTextColor.GREEN)))
            }
            sender.sendMessage(message)
        }
        if (entries.size > TRASH_PAGE) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_TRASH_MORE, (entries.size - TRASH_PAGE).toString())
        }
    }

    @Subcommand("waystones trash ignore")
    @CommandPermission("waystonewarps.admin.waystones.restore")
    @Description("Hide the deleted waystones in the trash now from the startup message until another one is deleted")
    fun onTrashIgnore(sender: CommandSender) {
        val count = trashNotice.ignore()
        if (count == null) {
            send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_TRASH_IGNORE_FAILED)
            return
        }
        send(sender, NamedTextColor.GREEN, LocalizationKeys.COMMAND_WAYSTONES_TRASH_IGNORED, count.toString())
    }

    @Subcommand("waystones restore")
    @CommandPermission("waystonewarps.admin.waystones.restore")
    @CommandCompletion("@nothing force")
    @Syntax("<id> [force]")
    @Description("Put a deleted waystone back, with its co-owners, whitelist and discoveries. 'force' restores even over a build")
    fun onRestore(sender: CommandSender, idText: String, @Optional force: String?) {
        val entry = when (val match = findDeletedWarps.byIdPrefix(idText)) {
            is FindDeletedWarps.IdMatch.Found -> match.entry
            FindDeletedWarps.IdMatch.None -> {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_NOT_FOUND, idText)
                return
            }
            is FindDeletedWarps.IdMatch.Ambiguous -> {
                send(sender, NamedTextColor.RED, LocalizationKeys.COMMAND_WAYSTONES_RESTORE_AMBIGUOUS, idText)
                return
            }
        }
        ops.restore(sender, entry.id, idText, force.equals("force", ignoreCase = true))
    }

    @Subcommand("waystones inactive")
    @CommandPermission("waystonewarps.admin.waystones.list")
    @Syntax("[days]")
    @Description("List the waystones whose owner and co-owners have not been on for that many days")
    fun onInactive(sender: CommandSender, @Default("0") days: Int) {
        val limit = if (days > 0) days.coerceAtMost(36500) else configService.getInactiveOwnerDays()
        if (limit <= 0) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_NEEDS_DAYS)
            return
        }
        // The player data is read off the main thread, so the answer comes back later, on the global thread
        inactiveRunner.scan(limit) { found ->
            if (sender is Player) {
                schedulerService.scheduleForPlayer(sender.uniqueId, 1) { reportInactive(sender, limit, found) }
            } else {
                reportInactive(sender, limit, found)
            }
        }
    }

    private fun reportInactive(sender: CommandSender, days: Int, found: List<InactiveWarps.Inactive>) {
        if (found.isEmpty()) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_NONE)
            return
        }
        send(sender, NamedTextColor.GOLD, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_HEADER, days.toString(), found.size.toString())
        val now = Instant.now()
        found.take(TRASH_PAGE).forEach { item ->
            val warp = item.warp
            val line = ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_ENTRY,
                warp.id.toString().take(8), WarpNames.plain(warp.name), ops.worldName(warp),
                warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString(),
                ops.ownerName(warp.playerId), InactiveWarps.daysAgo(item.lastActivity, now).toString())
            var message: Component = Component.text(line, NamedTextColor.GRAY)
            if (sender is Player) {
                message = message
                    .clickEvent(ClickEvent.copyToClipboard(warp.id.toString()))
                    .hoverEvent(HoverEvent.showText(
                        Component.text(ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY_HOVER), NamedTextColor.GREEN)))
            }
            sender.sendMessage(message)
        }
        if (found.size > TRASH_PAGE) {
            send(sender, NamedTextColor.YELLOW, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_MORE, (found.size - TRASH_PAGE).toString())
        }
        send(sender, NamedTextColor.GRAY, LocalizationKeys.COMMAND_WAYSTONES_INACTIVE_ACTION,
            configService.getInactiveOwnerAction().name)
    }

    private fun reasonKey(reason: DeleteReason): String = when (reason) {
        DeleteReason.PLAYER_BREAK -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_PLAYER_BREAK
        DeleteReason.ADMIN_DELETE -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_ADMIN_DELETE
        DeleteReason.INACTIVE -> LocalizationKeys.COMMAND_WAYSTONES_TRASH_REASON_INACTIVE
    }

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
        ops.teleport(player, warp)
    }

    @Subcommand("waystones delete")
    @CommandPermission("waystonewarps.admin.waystones.delete")
    @Syntax("<id>")
    @Description("Delete a waystone. The owner is refunded what it cost, if refunds are on")
    fun onDelete(sender: CommandSender, idText: String) {
        val warp = resolve(sender, idText) ?: return
        ops.delete(sender, warp)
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
        ops.transfer(sender, warp, newOwner, playerName, idText)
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

    private fun sendEntry(sender: CommandSender, warp: Warp) {
        val line = ops.text(
            sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY,
            warp.id.toString().take(8), WarpNames.plain(warp.name), ops.worldName(warp),
            warp.position.x.toString(), warp.position.y.toString(), warp.position.z.toString(),
            ops.ownerName(warp.playerId)
        )
        var message: Component = Component.text(line, NamedTextColor.GRAY)
        if (sender is Player) {
            message = message
                .clickEvent(ClickEvent.copyToClipboard(warp.id.toString()))
                .hoverEvent(HoverEvent.showText(
                    Component.text(ops.text(sender, LocalizationKeys.COMMAND_WAYSTONES_ENTRY_HOVER), NamedTextColor.GREEN)))
        }
        sender.sendMessage(message)
    }

    private fun send(sender: CommandSender, color: NamedTextColor, key: String, vararg args: Any?) = ops.send(sender, color, key, *args)
}

/** The most entries the trash and inactive lists print. */
private const val TRASH_PAGE = 30
