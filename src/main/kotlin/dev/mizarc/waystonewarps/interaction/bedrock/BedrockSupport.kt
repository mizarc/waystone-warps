package dev.mizarc.waystonewarps.interaction.bedrock

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * Entry point for Bedrock support.
 *
 * Every menu asks [isBedrock] when it opens. When it is true the menu shows a native Bedrock form instead of an
 * inventory GUI. Bedrock players are recognised through Geyser's own API, which works however Geyser
 * authenticates players (including offline mode), or through Floodgate's API when Floodgate is installed
 * and Geyser is not running inside this server.
 *
 * This object deliberately never references Geyser, Floodgate or Cumulus classes in its own signatures, so it is
 * always safe to load, even on servers with neither installed. All of that code lives in [BedrockForms] and the
 * detector objects below, which are only touched once the matching API is known to be present.
 */
object BedrockSupport {
    internal lateinit var plugin: Plugin
        private set

    @Volatile
    private var geyserAvailable = false

    @Volatile
    private var floodgateAvailable = false

    /** True when Geyser or Floodgate was found and forms are on. Plain memory read, safe from any thread. */
    val formsActive: Boolean get() = geyserAvailable || floodgateAvailable

    /**
     * Works out which Bedrock APIs are available. Call once while the plugin enables.
     */
    fun initialize(plugin: Plugin) {
        this.plugin = plugin
        geyserAvailable = false
        floodgateAvailable = false

        if (!plugin.config.getBoolean("integrations.bedrock.forms_enabled", true)) {
            plugin.logger.info("Bedrock forms are disabled in the config.")
            return
        }

        detect()

        // Geyser or Floodgate may still be loading, so look again once the server has finished starting
        Bukkit.getGlobalRegionScheduler().execute(plugin, Runnable {
            detect()
            when {
                geyserAvailable -> plugin.logger.info("Geyser found, Bedrock players will get native form menus.")
                floodgateAvailable -> plugin.logger.info("Floodgate found, Bedrock players will get native form menus.")
                else -> plugin.logger.info("Neither Geyser nor Floodgate found, Bedrock players will use the regular inventory menus.")
            }
        })
    }

    private fun detect() {
        val loader = plugin.javaClass.classLoader
        geyserAvailable = classExists("org.geysermc.geyser.api.GeyserApi", loader)
        floodgateAvailable = classExists("org.geysermc.floodgate.api.FloodgateApi", loader)
    }

    private fun classExists(name: String, loader: ClassLoader): Boolean {
        return try {
            Class.forName(name, false, loader)
            true
        } catch (ignored: Throwable) {
            false
        }
    }

    /**
     * Whether the player is on Bedrock Edition and should be shown forms.
     */
    fun isBedrock(player: Player): Boolean {
        return isGeyserPlayer(player.uniqueId) || isFloodgatePlayer(player.uniqueId)
    }

    internal fun isGeyserPlayer(playerId: UUID): Boolean = geyserAvailable && GeyserDetector.isBedrock(playerId)

    internal fun isFloodgatePlayer(playerId: UUID): Boolean = floodgateAvailable && FloodgateDetector.isBedrock(playerId)
}

/**
 * Only ever used when Geyser's API is present.
 */
private object GeyserDetector {
    fun isBedrock(playerId: UUID): Boolean {
        return try {
            org.geysermc.geyser.api.GeyserApi.api().isBedrockPlayer(playerId) == true
        } catch (ignored: Throwable) {
            false
        }
    }
}

/**
 * Only ever used when Floodgate's API is present.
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
