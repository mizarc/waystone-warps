package dev.mizarc.waystonewarps.domain.skins

import dev.mizarc.waystonewarps.domain.warps.WarpNames

/** The cost groups a search can filter by when written in double quotes, such as `"FREE"`. */
enum class CostGroup { FREE, EXPERIENCE, SELF }

/**
 * A parsed search. [text] is normalised (lower case, no colour codes, `_` as a space); [costGroups] is empty unless the
 * player quoted `"FREE"`, `"EXPERIENCE"` or `"SELF"`, in which case only skins with one of those costs are kept.
 */
data class SkinQuery(val text: String, val costGroups: Set<CostGroup>) {
    val isEmpty: Boolean get() = text.isEmpty() && costGroups.isEmpty()
    internal val tokens: List<String> get() = text.split(' ').filter { it.isNotEmpty() }
}

/**
 * Searches skins and packs. A cost is never matched as text: `diamond` does not find a skin that costs diamonds.
 * Only the quoted words above filter by cost, and anything else in quotes is just text.
 *
 * Results keep the order of what matched: first by name, then description, then tags, then blocks; within one of
 * those, in their original order. Every word of the query must appear in the one field that matched.
 * - A skin has a name (its own name, or its first block's name when it has none), tags and blocks.
 * - A pack has a display name and a description; its skins' names, tags and blocks count as the pack's tags and blocks,
 *   so searching the pack list for a block finds the packs that contain it.
 */
object SkinSearch {
    private const val NAME = 0
    private const val DESCRIPTION = 1
    private const val TAGS = 2
    private const val BLOCKS = 3

    fun parse(raw: String): SkinQuery {
        val groups = mutableSetOf<CostGroup>()
        val text = StringBuilder()
        var last = 0
        for (match in Regex("\"([^\"]*)\"").findAll(raw)) {
            text.append(raw, last, match.range.first).append(' ')
            last = match.range.last + 1
            val inner = match.groupValues[1].trim()
            val group = CostGroup.entries.firstOrNull { it.name.equals(inner, ignoreCase = true) }
            if (group != null) groups += group else text.append(inner)
        }
        text.append(raw, last, raw.length)
        return SkinQuery(normalize(text.toString().replace("\"", " ")), groups)
    }

    /** Lower case, colour codes and `&` codes removed, `_` and runs of spaces turned into single spaces. */
    fun normalize(typed: String): String =
        WarpNames.plain(WarpNames.fromTyped(typed)).lowercase().replace('_', ' ').trim().replace(Regex("\\s+"), " ")

    fun searchSkins(skins: List<Skin>, query: SkinQuery): List<Skin> {
        if (query.isEmpty) return skins
        return rank(skins) { skin ->
            if (!costAllowed(skin, query)) null else tierOf(query, skinFields(skin))
        }
    }

    fun searchPacks(packs: List<SkinPack>, query: SkinQuery): List<SkinPack> {
        if (query.isEmpty) return packs
        return rank(packs) { pack ->
            val skins = pack.skins.filter { costAllowed(it, query) }
            if (query.costGroups.isNotEmpty() && skins.isEmpty()) return@rank null
            val fields = listOf(
                NAME to listOf(normalize(pack.displayName)),
                DESCRIPTION to listOf(normalize(pack.description)),
                TAGS to skins.flatMap { it.tags }.map { normalize(it) },
                BLOCKS to skins.flatMap { listOf(skinName(it)) + it.blocks.map { b -> normalize(b) } }
            )
            tierOf(query, fields)
        }
    }

    private fun <T> rank(items: List<T>, tier: (T) -> Int?): List<T> =
        items.mapNotNull { item -> tier(item)?.let { it to item } }.sortedBy { it.first }.map { it.second }

    /** The best field that matches, or null. A query with only a cost filter matches at the first tier. */
    private fun tierOf(query: SkinQuery, fields: List<Pair<Int, List<String>>>): Int? {
        if (query.text.isEmpty()) return NAME
        for (tier in listOf(NAME, DESCRIPTION, TAGS, BLOCKS)) {
            val values = fields.filter { it.first == tier }.flatMap { it.second }
            if (values.any { contains(it, query) } || contains(values.joinToString(" "), query)) return tier
        }
        return null
    }

    private fun contains(field: String, query: SkinQuery): Boolean =
        field.isNotEmpty() && query.tokens.all { it in field }

    private fun skinName(skin: Skin): String = normalize(skin.name ?: skin.blocks.firstOrNull().orEmpty())

    private fun skinFields(skin: Skin): List<Pair<Int, List<String>>> = listOf(
        NAME to listOf(skinName(skin)),
        TAGS to skin.tags.map { normalize(it) },
        BLOCKS to skin.blocks.map { normalize(it) }
    )

    private fun costAllowed(skin: Skin, query: SkinQuery): Boolean {
        if (query.costGroups.isEmpty()) return true
        val type = skin.cost.type
        return query.costGroups.any { group ->
            when (group) {
                CostGroup.FREE -> type == SkinCostType.FREE
                CostGroup.SELF -> type == SkinCostType.SELF
                CostGroup.EXPERIENCE -> type == SkinCostType.XP_LEVELS || type == SkinCostType.XP_POINTS
            }
        }
    }
}
