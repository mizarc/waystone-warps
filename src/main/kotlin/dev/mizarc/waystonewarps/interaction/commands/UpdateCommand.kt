package dev.mizarc.waystonewarps.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Description
import co.aikar.commands.annotation.Subcommand
import dev.mizarc.waystonewarps.WaystoneWarps
import org.bukkit.command.CommandSender
import org.bukkit.plugin.java.JavaPlugin

@CommandAlias("waystonewarps|ww")
class UpdateCommand : BaseCommand() {
    @Subcommand("update")
    @CommandPermission("waystonewarps.admin.update")
    @Description("Check GitHub for a newer version and download it")
    fun onUpdate(sender: CommandSender) {
        JavaPlugin.getPlugin(WaystoneWarps::class.java).updateChecker?.checkNow(sender)
    }
}
