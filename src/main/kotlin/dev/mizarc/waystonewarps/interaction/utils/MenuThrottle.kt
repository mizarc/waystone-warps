package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.interaction.localization.LocalizationKeys
import dev.mizarc.waystonewarps.interaction.localization.LocalizationProvider
import dev.mizarc.waystonewarps.interaction.messaging.PrimaryColourPalette
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player

/** The menu click limit (`menu_action_cooldown` in config.yml), shared by every menu that uses it. */
object MenuThrottle {
    private val throttle = ActionThrottle()

    /**
     * True when the player may do [action] now. When they are going too fast the action bar says so and this returns
     * false, so the caller should stop. A [cooldownSeconds] of 0 turns the limit off.
     */
    fun allow(player: Player, action: String, cooldownSeconds: Int, localizationProvider: LocalizationProvider): Boolean {
        if (cooldownSeconds <= 0) return true
        if (throttle.tryAcquire(player.uniqueId, action, cooldownSeconds * 1000L)) return true
        player.sendActionBar(
            Component.text(localizationProvider.get(
                player.uniqueId, LocalizationKeys.FEEDBACK_MENU_TOO_FAST, cooldownSeconds.toString()
            )).color(PrimaryColourPalette.CANCELLED.color)
        )
        return false
    }
}
