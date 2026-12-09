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

    /**
     * Escapes a value for a pattern that goes through `MessageFormat`. Each run of `'`, `{` and `}` is handled as one
     * piece: a run holding a brace is quoted whole (its `'` doubled inside the quotes), a run of only `'` is doubled.
     */
    fun escapeForMessageFormat(value: String): String {
        if (value.none { it == '\'' || it == '{' || it == '}' }) return value
        val sb = StringBuilder(value.length + 8)
        var i = 0
        while (i < value.length) {
            if (value[i] != '\'' && value[i] != '{' && value[i] != '}') { sb.append(value[i++]); continue }
            var j = i
            while (j < value.length && (value[j] == '\'' || value[j] == '{' || value[j] == '}')) j++
            val run = value.substring(i, j)
            val doubled = run.replace("'", "''")
            if (run.any { it != '\'' }) sb.append('\'').append(doubled).append('\'') else sb.append(doubled)
            i = j
        }
        return sb.toString()
    }
}
