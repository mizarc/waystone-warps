package dev.mizarc.waystonewarps.domain.warps

/**
 * Colour and formatting codes in waystone names.
 *
 * Players type codes with an ampersand, the way they do in an anvil on most servers: `&6Spawn` for gold,
 * `&#FF8800Spawn` for a hex colour, `&l` for bold. Names are stored with the real section-sign codes
 * (`§6Spawn`), which every Minecraft client draws as colour with no further processing.
 *
 * Supported: colours `&0`-`&f`, hex `&#RRGGBB`, bold `&l`, strikethrough `&m`, underline `&n`, italic `&o` and
 * reset `&r`. Obfuscated text (`&k`) is dropped because it makes a name unreadable. `&&` types a plain ampersand.
 */
object WarpNames {
    private const val SECTION = '§'
    private const val AMPERSAND = '&'

    // Characters that follow a code marker and make it a valid code (obfuscated is deliberately missing).
    private const val CODE_CHARS = "0123456789abcdefABCDEFlLmMnNoOrR"
    private const val HEX_DIGITS = "0123456789abcdefABCDEF"

    // The sixteen legacy colours, used to approximate hex colours where only these exist (Bedrock forms).
    private val LEGACY_COLOURS = mapOf(
        '0' to 0x000000, '1' to 0x0000AA, '2' to 0x00AA00, '3' to 0x00AAAA,
        '4' to 0xAA0000, '5' to 0xAA00AA, '6' to 0xFFAA00, '7' to 0xAAAAAA,
        '8' to 0x555555, '9' to 0x5555FF, 'a' to 0x55FF55, 'b' to 0x55FFFF,
        'c' to 0xFF5555, 'd' to 0xFF55FF, 'e' to 0xFFFF55, 'f' to 0xFFFFFF
    )

    /**
     * Turns what a player typed into the stored form. Section-sign codes already in the text are kept.
     */
    fun fromTyped(typed: String): String {
        val result = StringBuilder()
        var i = 0
        while (i < typed.length) {
            val current = typed[i]
            val next = typed.getOrNull(i + 1)

            when {
                current == AMPERSAND && next == AMPERSAND -> {
                    result.append(AMPERSAND)
                    i += 2
                }
                current == AMPERSAND && next == '#' && isHex(typed, i + 2) -> {
                    result.append(SECTION).append('x')
                    for (digit in typed.substring(i + 2, i + 8).lowercase()) result.append(SECTION).append(digit)
                    i += 8
                }
                current == AMPERSAND && next != null && (next == 'k' || next == 'K') -> i += 2
                current == AMPERSAND && next != null && CODE_CHARS.indexOf(next) >= 0 -> {
                    result.append(SECTION).append(next.lowercaseChar())
                    i += 2
                }
                current == SECTION && next != null && (next == 'k' || next == 'K') -> i += 2
                else -> {
                    result.append(current)
                    i++
                }
            }
        }
        return result.toString()
    }

    /**
     * The name without any colour or formatting codes. Use this for sorting, searching and blank checks.
     */
    fun plain(name: String): String {
        val result = StringBuilder()
        var i = 0
        while (i < name.length) {
            if (name[i] == SECTION && i + 1 < name.length) {
                i += 2
            } else {
                result.append(name[i])
                i++
            }
        }
        return result.toString()
    }

    /**
     * Turns a stored name back into what a player would type, so it can be edited with its codes visible.
     */
    fun toTyped(name: String): String {
        val result = StringBuilder()
        var i = 0
        while (i < name.length) {
            val current = name[i]
            val next = name.getOrNull(i + 1)

            when {
                current == SECTION && next != null && next.lowercaseChar() == 'x' && hexSequenceAt(name, i) != null -> {
                    result.append("&#").append(hexSequenceAt(name, i))
                    i += 14
                }
                current == SECTION && next != null -> {
                    result.append(AMPERSAND).append(next)
                    i += 2
                }
                // A literal ampersand that would be read as a code has to be doubled to survive the round trip
                current == AMPERSAND && next != null && (next == AMPERSAND || next == SECTION || next == '#' || CODE_CHARS.indexOf(next) >= 0 ||
                        next == 'k' || next == 'K') -> {
                    result.append("&&")
                    i++
                }
                else -> {
                    result.append(current)
                    i++
                }
            }
        }
        return result.toString()
    }

    /**
     * The name adjusted for Bedrock forms, which only know the sixteen legacy colours: hex colours become the
     * nearest legacy colour, and Java-only strikethrough/underline (which Bedrock reuses for other colours) go.
     */
    fun forBedrock(name: String): String {
        val result = StringBuilder()
        var i = 0
        while (i < name.length) {
            val current = name[i]
            val next = name.getOrNull(i + 1)

            when {
                current == SECTION && next != null && next.lowercaseChar() == 'x' && hexSequenceAt(name, i) != null -> {
                    val rgb = hexSequenceAt(name, i)!!.toInt(16)
                    result.append(SECTION).append(nearestLegacyColour(rgb))
                    i += 14
                }
                current == SECTION && next != null && (next == 'm' || next == 'n' || next == 'M' || next == 'N') -> i += 2
                else -> {
                    result.append(current)
                    i++
                }
            }
        }
        return result.toString()
    }

    private fun isHex(text: String, start: Int): Boolean {
        if (start + 6 > text.length) return false
        return (start until start + 6).all { HEX_DIGITS.indexOf(text[it]) >= 0 }
    }

    /** The six hex digits of a `§x§R§R§G§G§B§B` sequence starting at [start], or null if there isn't one. */
    private fun hexSequenceAt(text: String, start: Int): String? {
        if (start + 14 > text.length) return null
        val digits = StringBuilder()
        for (pair in 0 until 6) {
            val marker = text[start + 2 + pair * 2]
            val digit = text[start + 3 + pair * 2]
            if (marker != SECTION || HEX_DIGITS.indexOf(digit) < 0) return null
            digits.append(digit)
        }
        return digits.toString()
    }

    private fun nearestLegacyColour(rgb: Int): Char {
        val red = (rgb shr 16) and 0xFF
        val green = (rgb shr 8) and 0xFF
        val blue = rgb and 0xFF
        return LEGACY_COLOURS.minByOrNull { (_, colour) ->
            val dr = red - ((colour shr 16) and 0xFF)
            val dg = green - ((colour shr 8) and 0xFF)
            val db = blue - (colour and 0xFF)
            dr * dr + dg * dg + db * db
        }!!.key
    }
}
