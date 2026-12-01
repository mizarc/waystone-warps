package dev.mizarc.waystonewarps.interaction.commands

import co.aikar.commands.BaseCommand
import co.aikar.commands.annotation.CommandAlias
import co.aikar.commands.annotation.CommandPermission
import co.aikar.commands.annotation.Description
import co.aikar.commands.annotation.Subcommand
import dev.mizarc.waystonewarps.WaystoneWarps
import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@CommandAlias("waystonewarps|ww")
class ReloadCommand : BaseCommand(), KoinComponent {
    private val localizationProvider: LocalizationProvider by inject()

    @Subcommand("reload")
    @CommandPermission("waystonewarps.admin.reload")
    @Description("Reload config.yml and the language files without restarting")
    fun onReload(sender: CommandSender) {
        val reloaded = JavaPlugin.getPlugin(WaystoneWarps::class.java).reloadSettings()

        // Look the message up after reloading so it uses the freshly loaded language files
        val key = if (reloaded) LocalizationKeys.COMMAND_RELOAD_SUCCESS else LocalizationKeys.COMMAND_RELOAD_FAILED
        val message = if (sender is Player) {
            localizationProvider.get(sender.uniqueId, key)
        } else {
            localizationProvider.getConsole(key)
        }
        sender.sendMessage(Component.text(message, if (reloaded) NamedTextColor.GREEN else NamedTextColor.RED))
    }
}
