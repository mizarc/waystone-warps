package dev.mizarc.waystonewarps.domain.skins

/**
 * Turns the plain map of one `skins/<id>.yml` file into a [SkinPack]. Pure: material checks are passed in.
 * Bad skins are skipped with a warning; a pack with no valid skin returns null.
 *
 * @param isBlock true if the (uppercase) material name is a placeable block.
 * @param isItem true if the (uppercase) material name is an item usable as an icon.
 * @param isParticle true if the (uppercase) particle name can be shown without extra data.
 */
class SkinPackParser(
    private val isBlock: (String) -> Boolean,
    private val isItem: (String) -> Boolean,
    private val isParticle: (String) -> Boolean = { true }
) {
    fun parse(id: String, raw: Map<*, *>, warn: (String) -> Unit = {}): SkinPack? {
        val skinsRaw = raw["skins"] as? Map<*, *>
        if (skinsRaw == null) {
            warn("no 'skins' section")
            return null
        }
        val packSlot = parseMainSlot(raw["main_slot"]) { warn(it) }
        val skins = ArrayList<Skin>()
        for ((rawKey, rawEntry) in skinsRaw) {
            val key = rawKey?.toString()?.trim().orEmpty()
            if (key.isEmpty()) { warn("a skin has an empty key, skipped"); continue }
            val entry = rawEntry as? Map<*, *>
            if (entry == null) { warn("skin '$key' is not a section, skipped"); continue }
            parseSkin(id, key, entry, packSlot) { warn("skin '$key': $it") }?.let { skins += it }
        }
        if (skins.isEmpty()) {
            warn("no usable skins")
            return null
        }
        val displayName = raw["displayname"]?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: id
        val description = raw["description"]?.toString()?.trim().orEmpty()
        val icon = normalizeMaterial(raw["icon"])?.takeIf(isItem) ?: run {
            if (raw["icon"] != null) warn("icon '${raw["icon"]}' is not a valid item, using ${DEFAULT_PACK_ICON}")
            DEFAULT_PACK_ICON
        }
        return SkinPack(id, displayName, description, icon, skins)
    }

    private fun parseSkin(packId: String, key: String, entry: Map<*, *>, packSlot: Int?, warn: (String) -> Unit): Skin? {
        val list = entry["blocks"] as? List<*>
        if (list == null || list.size != BLOCK_COUNT) {
            warn("needs a 'blocks' list of exactly $BLOCK_COUNT materials, skipped")
            return null
        }
        val blocks = list.map { normalizeMaterial(it) }
        val bad = blocks.indices.firstOrNull { blocks[it] == null || !isBlock(blocks[it]!!) }
        if (bad != null) {
            warn("block ${bad + 1} '${list[bad]}' is not a valid block, skipped")
            return null
        }
        val blockNames = blocks.map { it!! }
        // The skin's own `main_slot` wins over the pack's; neither set keeps the original rules (first block)
        val mainSlot = if (entry["main_slot"] != null) parseMainSlot(entry["main_slot"], warn) ?: packSlot else packSlot
        val ownBlock = blockNames[mainSlot ?: 0]
        val icon = normalizeMaterial(entry["icon"])?.takeIf(isItem) ?: run {
            if (entry["icon"] != null) warn("icon '${entry["icon"]}' is not a valid item, using $ownBlock")
            ownBlock
        }
        var cost = SkinCostParser.parse(
            entry["cost_type"]?.toString(), entry["cost"]?.toString(), entry["amount"], ownBlock, warn
        )
        // An item cost naming something that is not a real item must never charge a stand-in item
        if (cost.type == SkinCostType.ITEM) {
            val material = SkinCostParser.materialOf(cost.item)
            if (material == null || !isItem(material)) {
                warn("cost item '${cost.item}' is not a valid item, treating as FREE")
                cost = SkinCost.FREE
            }
        }
        val name = entry["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return Skin(key, packId, name, blockNames, icon, cost, parseTags(entry["tags"]), parseEffects(entry, warn), mainSlot)
    }

    /** `main_slot`: which of the five blocks (1 to 5, in structure order) is the main block. Null if missing or not valid. */
    private fun parseMainSlot(raw: Any?, warn: (String) -> Unit): Int? {
        if (raw == null) return null
        val slot = raw.toString().trim().toIntOrNull()
        if (slot == null || slot !in 1..BLOCK_COUNT) {
            warn("main_slot '$raw' must be a number from 1 to $BLOCK_COUNT, ignoring it")
            return null
        }
        return slot - 1
    }

    /** `arrival_sound`, `arrival_particle`, `departure_sound`, `departure_particle`. A bad value is warned about and left out. */
    private fun parseEffects(entry: Map<*, *>, warn: (String) -> Unit): SkinEffects {
        fun effect(prefix: String) = SkinEffect(
            sound = parseSound(prefix + "_sound", entry[prefix + "_sound"], warn),
            particle = parseParticle(prefix + "_particle", entry[prefix + "_particle"], warn)
        )
        return SkinEffects(departure = effect("departure"), arrival = effect("arrival"))
    }

    private fun parseSound(field: String, raw: Any?, warn: (String) -> Unit): String? {
        if (raw == null) return null
        val sound = SkinEffects.normalizeSound(raw)
        if (sound == null) warn("$field '$raw' is not a sound key such as block.amethyst_block.chime, no sound")
        return sound
    }

    private fun parseParticle(field: String, raw: Any?, warn: (String) -> Unit): String? {
        if (raw == null) return null
        val particle = SkinEffects.normalizeParticle(raw)?.takeIf(isParticle)
        if (particle == null) warn("$field '$raw' is not a particle that can be shown, no particle")
        return particle
    }

    private fun parseTags(raw: Any?): List<String> = when (raw) {
        null -> emptyList()
        is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        else -> raw.toString().split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    companion object {
        const val BLOCK_COUNT = 5
        const val DEFAULT_PACK_ICON = "LODESTONE"

        /** `minecraft:Stone Bricks` -> `STONE_BRICKS`; null if blank. */
        fun normalizeMaterial(raw: Any?): String? {
            val s = raw?.toString()?.trim()?.lowercase()?.removePrefix("minecraft:")?.replace(' ', '_').orEmpty()
            return s.uppercase().ifEmpty { null }
        }
    }
}
