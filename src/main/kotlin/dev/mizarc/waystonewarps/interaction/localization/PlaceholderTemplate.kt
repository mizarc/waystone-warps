package dev.mizarc.waystonewarps.interaction.localization

import java.util.UUID

/** Resolves `%token%` placeholders in a raw message template. See [PlaceholderTemplate] for the scanning rules. */
fun interface TemplateResolver {
    /**
     * @param escapeForMessageFormat true when the result is fed to `MessageFormat` afterwards, so every spliced value
     * must be escaped with [PlaceholderTemplate.escapeForMessageFormat].
     */
    fun resolve(playerId: UUID?, template: String, escapeForMessageFormat: Boolean): String
}

/** Pure `%token%` scanner (no regex, no Bukkit). */
object PlaceholderTemplate {
    private const val MAX_TOKEN = 64

    /**
     * Replaces each `%token%` with `replace(token)`. A null result leaves `%token%` as written. A `%` without a closing
     * `%` within 64 characters, an empty token (`%%`) or a token containing whitespace is a literal percent sign.
     * Replacement values are never scanned again.
     */
    fun expand(template: String, replace: (String) -> String?): String {
        if (template.indexOf('%') < 0) return template
        val out = StringBuilder(template.length + 16)
        var i = 0
        while (i < template.length) {
            val c = template[i]
            if (c != '%') { out.append(c); i++; continue }
            val end = closingIndex(template, i)
            if (end < 0) { out.append(c); i++; continue }
            val token = template.substring(i + 1, end)
            val value = replace(token)
            if (value == null) {
                // Not ours: keep the opening % literal and rescan from the next char, so "%a %b%" still finds %b%
                out.append(c); i++
            } else {
                out.append(value); i = end + 1
            }
        }
        return out.toString()
    }

    /** Index of the closing `%` of a token starting at [open], or -1 when it is not a valid token. */
    private fun closingIndex(s: String, open: Int): Int {
        val limit = minOf(s.length - 1, open + MAX_TOKEN + 1)
        var j = open + 1
        while (j <= limit) {
            val ch = s[j]
            if (ch == '%') return if (j == open + 1) -1 else j
            if (ch.isWhitespace()) return -1
            j++
        }
        return -1
    }

    /** Escapes a value for a pattern that goes through `MessageFormat`: `'` -> `''`, `{` -> `'{'`, `}` -> `'}'`. */
    fun escapeForMessageFormat(value: String): String {
        if (value.none { it == '\'' || it == '{' || it == '}' }) return value
        val sb = StringBuilder(value.length + 8)
        for (ch in value) when (ch) {
            '\'' -> sb.append("''")
            '{' -> sb.append("'{'")
            '}' -> sb.append("'}'")
            else -> sb.append(ch)
        }
        return sb.toString()
    }
}
