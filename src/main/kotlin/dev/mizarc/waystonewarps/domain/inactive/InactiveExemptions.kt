package dev.mizarc.waystonewarps.domain.inactive

import java.util.UUID

/** Turns the `inactive_owner_exempt` list of config.yml (UUIDs or player names) into player ids. */
object InactiveExemptions {
    /** [ids] are the owners to leave alone; [unresolved] are the entries that were neither a UUID nor a known name. */
    data class Resolved(val ids: Set<UUID>, val unresolved: List<String>)

    /** A UUID is taken as it is (dashes optional); anything else is looked up as a name with [byName]. */
    fun resolve(entries: List<String>, byName: (String) -> UUID?): Resolved {
        val ids = LinkedHashSet<UUID>()
        val unresolved = ArrayList<String>()
        for (raw in entries) {
            val text = raw.trim()
            if (text.isEmpty()) continue
            val id = parseUuid(text) ?: byName(text)
            if (id == null) unresolved += text else ids += id
        }
        return Resolved(ids, unresolved)
    }

    private fun parseUuid(text: String): UUID? {
        val plain = text.replace("-", "")
        if (plain.length != 32 || !plain.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return try {
            UUID.fromString(plain.replaceFirst(
                Regex("(.{8})(.{4})(.{4})(.{4})(.{12})"), "$1-$2-$3-$4-$5"))
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
