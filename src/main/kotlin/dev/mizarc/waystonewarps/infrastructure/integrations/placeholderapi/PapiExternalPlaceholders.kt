package dev.mizarc.waystonewarps.infrastructure.integrations.placeholderapi

import dev.mizarc.waystonewarps.interaction.localization.ExternalPlaceholders
import me.clip.placeholderapi.PlaceholderAPI
import org.bukkit.Bukkit
import java.util.UUID

/**
 * Looks up other plugins' placeholders (`%player_name%`, `%vault_eco_balance%`) for the message resolver.
 *
 * PlaceholderAPI is asked ONE token at a time, so each value can be escaped on its own before it is put into a
 * message. PlaceholderAPI has no "is this known" call: a token that comes back unchanged is unknown, and the
 * resolver then leaves it as written. Only used while PlaceholderAPI is installed and enabled.
 *
 * Off the primary thread (async messages such as update notices) nothing is asked: other plugins' expansions are
 * not thread-safe and `Bukkit.getPlayer` must not be called there, so the token stays as written.
 */
class PapiExternalPlaceholders : ExternalPlaceholders {
    override fun resolve(playerId: UUID, token: String): String? {
        if (!Bukkit.isPrimaryThread()) return null
        val player = Bukkit.getPlayer(playerId) ?: return null
        val written = "%$token%"
        val result = runCatching { PlaceholderAPI.setPlaceholders(player, written) }.getOrNull() ?: return null
        return if (result == written) null else result
    }
}
