package dev.mizarc.waystonewarps.infrastructure.services

/**
 * Text helpers for the web map integrations (Dynmap now, squaremap and Pl3xMap later). Pure Kotlin with no map or
 * Bukkit classes, so it is safe to use from every integration and is unit tested.
 */
object MapMarkerText {
    private val COLOUR_CODE = Regex("§.")

    /** The name as plain text, so colour codes never show up in a marker label or popup. */
    fun plainName(name: String): String {
        val plain = name.replace(COLOUR_CODE, "").trim()
        return plain.ifEmpty { name }
    }

    /** Escapes text for use inside HTML, so a waystone or player name can never inject markup into a popup. */
    fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    /**
     * The popup HTML for a waystone: the name in bold, the owner on its own line (left out when [ownerName] is null),
     * then the coordinates in small text. [displayName] and [ownerName] are escaped here.
     */
    fun popupHtml(displayName: String, ownerName: String?, x: Int, y: Int, z: Int): String {
        val html = StringBuilder()
        html.append("<div style=\"line-height:1.3\">")
        html.append("<div style=\"font-weight:bold;overflow-wrap:break-word\">")
            .append(escapeHtml(displayName)).append("</div>")
        if (ownerName != null) {
            html.append("<div style=\"font-size:80%;white-space:nowrap\">by ")
                .append(escapeHtml(ownerName)).append("</div>")
        }
        html.append("<div style=\"font-size:60%;white-space:nowrap\">")
            .append("X: $x  Y: $y  Z: $z").append("</div>")
        html.append("</div>")
        return html.toString()
    }
}
