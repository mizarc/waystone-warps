package dev.mizarc.waystonewarps.interaction.localization

import dev.mizarc.waystonewarps.application.services.WaystonePlaceholders
import java.util.UUID

/** Looks up a `%token%` (without the percent signs) from an external placeholder source such as PlaceholderAPI. */
fun interface ExternalPlaceholders {
    /** @return the value, or null when the token is unknown. Must not be called for offline players. */
    fun resolve(playerId: UUID, token: String): String?
}

/**
 * Resolves `%token%` placeholders in a raw message template for one online player.
 * Own `%waystones_<param>%` tokens are tried first, then [external]; anything unknown stays literal.
 * Values are escaped for MessageFormat only when asked to, because the result goes through MessageFormat afterwards.
 */
class MessageTemplateResolver(
    private val own: WaystonePlaceholders?,
    private val external: ExternalPlaceholders?,
    private val isOnline: (UUID) -> Boolean
) : TemplateResolver {

    override fun resolve(playerId: UUID?, template: String, escapeForMessageFormat: Boolean): String {
        if (playerId == null || template.indexOf('%') < 0) return template
        if (own == null && external == null) return template
        if (!isOnline(playerId)) return template
        return PlaceholderTemplate.expand(template) { token ->
            val value = lookup(playerId, token) ?: return@expand null
            if (escapeForMessageFormat) PlaceholderTemplate.escapeForMessageFormat(value) else value
        }
    }

    private fun lookup(playerId: UUID, token: String): String? {
        if (own != null && token.startsWith(OWN_PREFIX, ignoreCase = true)) {
            own.resolve(playerId, token.substring(OWN_PREFIX.length))?.let { return it }
        }
        return external?.resolve(playerId, token)
    }

    private companion object {
        const val OWN_PREFIX = "waystones_"
    }
}
