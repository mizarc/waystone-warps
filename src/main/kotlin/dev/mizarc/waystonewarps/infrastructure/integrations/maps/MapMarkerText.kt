package dev.mizarc.waystonewarps.infrastructure.integrations.maps

/**
 * Text helpers for the web map integrations (every web map integration). Pure Kotlin with no map or
 * Bukkit classes, so it is safe to use from every integration and is unit tested.
 */
object MapMarkerText {
    private val COLOUR_CODE = Regex("§.")

    // Minecraft's sixteen legacy colour codes.
    private val LEGACY_COLOURS = mapOf(
        '0' to 0x000000, '1' to 0x0000AA, '2' to 0x00AA00, '3' to 0x00AAAA,
        '4' to 0xAA0000, '5' to 0xAA00AA, '6' to 0xFFAA00, '7' to 0xAAAAAA,
        '8' to 0x555555, '9' to 0x5555FF, 'a' to 0x55FF55, 'b' to 0x55FFFF,
        'c' to 0xFF5555, 'd' to 0xFF55FF, 'e' to 0xFFFF55, 'f' to 0xFFFFFF
    )

    /**
     * The first colour in a name as 0xRRGGBB, or null. Understands the legacy section-sign codes (a gold name starts
     * with the section sign followed by 6) and the hex form (section sign, x, then six more section-sign pairs).
     * Formatting codes such as bold or italic are ignored.
     */
    fun firstColour(name: String): Int? {
        var i = 0
        while (i < name.length - 1) {
            if (name[i] == '§') {
                val code = name[i + 1].lowercaseChar()
                if (code == 'x') {
                    val digits = StringBuilder()
                    var j = i + 2
                    while (digits.length < 6 && j + 1 < name.length && name[j] == '§') {
                        digits.append(name[j + 1])
                        j += 2
                    }
                    if (digits.length == 6) digits.toString().toIntOrNull(16)?.let { return it }
                } else {
                    LEGACY_COLOURS[code]?.let { return it }
                }
            }
            i++
        }
        return null
    }

    /** The outline colour for an icon with this fill: white on dark fills, dark blue on light ones. */
    fun outlineColour(fill: Int): Int {
        val red = (fill shr 16) and 0xFF
        val green = (fill shr 8) and 0xFF
        val blue = fill and 0xFF
        val isDark = (0.299 * red + 0.587 * green + 0.114 * blue) < 90
        return if (isDark) 0xFFFFFF else 0x10243A
    }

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

    /**
     * The name a web map uses for a server world, found among [mapNames], or null. A map may list a world by its
     * folder name (`world`) or by its namespaced key (`minecraft:overworld`), so both [worldName] and [worldKey] are
     * tried, exact spelling first and then ignoring case, and finally the key without its namespace.
     */
    fun matchWorldName(mapNames: Collection<String>, worldName: String, worldKey: String): String? {
        mapNames.firstOrNull { it == worldName }?.let { return it }
        mapNames.firstOrNull { it == worldKey }?.let { return it }
        mapNames.firstOrNull { it.equals(worldName, ignoreCase = true) }?.let { return it }
        mapNames.firstOrNull { it.equals(worldKey, ignoreCase = true) }?.let { return it }
        val bare = worldKey.substringAfter(':')
        if (bare.isNotEmpty() && bare != worldKey) {
            mapNames.firstOrNull { it.equals(bare, ignoreCase = true) }?.let { return it }
        }
        return null
    }
}
