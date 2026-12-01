package dev.mizarc.waystonewarps.interaction.bedrock

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * Entry point for Bedrock (Geyser/Floodgate) support.
 *
 * Every menu asks [isBedrock] when it opens. When it is true the menu shows a native Bedrock form instead of an
 * inventory GUI. This object deliberately never references Floodgate or Cumulus classes in its own signatures, so
 * it is always safe to load - even on servers that do not have Floodgate installed. All Floodgate-dependent code
 * lives in [BedrockForms] and [FloodgateDetector], which are only touched once Floodgate is known to be present.
 */
object BedrockSupport {
    internal lateinit var plugin: Plugin
        private set

    @Volatile
    private var formsAvailable = false

    /**
     * Checks for Floodgate and works out whether Bedrock forms can be used. Call once while the plugin enables.
     */
    fun initialize(plugin: Plugin) {
        this.plugin = plugin
        formsAvailable = false

        if (!plugin.config.getBoolean("bedrock.forms_enabled", true)) {
            plugin.logger.info("Bedrock forms are disabled in the config.")
            return
        }

        val floodgate = Bukkit.getPluginManager().getPlugin("floodgate")
        if (floodgate == null || !floodgate.isEnabled) {
            plugin.logger.info("Floodgate not found, Bedrock players will use the regular inventory menus.")
            return
        }

        formsAvailable = true
        plugin.logger.info("Floodgate found, Bedrock players will get native form menus.")
    }

    /**
     * Whether the player is on Bedrock Edition and should be shown forms.
     */
    fun isBedrock(player: Player): Boolean {
        return formsAvailable && FloodgateDetector.isBedrock(player.uniqueId)
    }
}

/**
 * Only ever loaded when Floodgate is installed.
 */
private object FloodgateDetector {
    fun isBedrock(playerId: UUID): Boolean {
        return try {
            org.geysermc.floodgate.api.FloodgateApi.getInstance()?.isFloodgatePlayer(playerId) == true
        } catch (ignored: Throwable) {
            false
        }
    }
}
