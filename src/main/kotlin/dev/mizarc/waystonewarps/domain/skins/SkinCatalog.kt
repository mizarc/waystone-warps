package dev.mizarc.waystonewarps.domain.skins

/** All skins from the enabled packs, in config order. Immutable; a reload builds a new one. */
class SkinCatalog(val packs: List<SkinPack>) {
    val skins: List<Skin> = packs.flatMap { it.skins }
    private val byKey: Map<String, Skin> = skins.associateBy { it.key }

    fun get(key: String?): Skin? = if (key == null) null else byKey[key]

    /** The SELF skin paid for with [block] (material name), used by the shift-right-click slab path. */
    fun selfSkinForBlock(block: String): Skin? =
        skins.firstOrNull { it.cost.type == SkinCostType.SELF && it.cost.item.equals(block, ignoreCase = true) }

    /**
     * The skin a newly built waystone gets, found by the block under the lodestone (the skin's main block when it has
     * a `main_slot`, otherwise index 2 of its blocks).
     * Skins that need a payment from the menu are never picked this way, so building cannot dodge their cost.
     */
    fun creationSkinForBase(block: String): Skin? =
        skins.firstOrNull { !it.cost.menuOnly && it.creationBlock.equals(block, ignoreCase = true) }

    /** The same skins all with [cost] (`skins_all_price`). Keys, blocks and icons are untouched. */
    fun withCost(cost: SkinCost): SkinCatalog =
        SkinCatalog(packs.map { pack -> pack.copy(skins = pack.skins.map { it.copy(cost = cost) }) })

    companion object {
        val EMPTY = SkinCatalog(emptyList())

        /**
         * Joins packs into a catalog. A repeated pack id or skin key is skipped with a warning (the first one wins),
         * and a pack left with no skins is dropped, so a waystone's saved key always means one skin.
         */
        fun build(packs: List<SkinPack>, warn: (String) -> Unit = {}): SkinCatalog {
            val seenPacks = HashSet<String>()
            val seenKeys = HashSet<String>()
            val result = ArrayList<SkinPack>()
            for (pack in packs) {
                if (!seenPacks.add(pack.id)) {
                    warn("skin pack '${pack.id}' is listed twice, ignoring the repeat")
                    continue
                }
                val kept = pack.skins.filter { skin ->
                    val fresh = seenKeys.add(skin.key)
                    if (!fresh) warn("skin '${skin.key}' in pack '${pack.id}' repeats a skin from an earlier pack, skipped")
                    fresh
                }
                if (kept.isEmpty()) warn("skin pack '${pack.id}' has no usable skins, skipped") else result += pack.copy(skins = kept)
            }
            return SkinCatalog(result)
        }
    }
}
