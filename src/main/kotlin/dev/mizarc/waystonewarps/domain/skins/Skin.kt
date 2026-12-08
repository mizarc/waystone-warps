package dev.mizarc.waystonewarps.domain.skins

/** How a skin is paid for. SELF = one of the skin's own block (the original shift-right-click behaviour). */
enum class SkinCostType { SELF, FREE, ITEM, XP_LEVELS, XP_POINTS, MONEY }

/**
 * @param item for SELF the skin's own block (material name), for ITEM a namespaced item id such as `minecraft:oak_log`.
 * @param amount whole number for SELF/ITEM/XP_*; may be fractional only for MONEY.
 */
data class SkinCost(val type: SkinCostType, val item: String? = null, val amount: Double = 0.0) {
    val isFree: Boolean get() = type == SkinCostType.FREE
    /** Costs that can only be paid from the menu, never by clicking the lodestone slab. */
    val menuOnly: Boolean get() = type != SkinCostType.SELF && type != SkinCostType.FREE

    companion object {
        val FREE = SkinCost(SkinCostType.FREE)
        fun self(block: String) = SkinCost(SkinCostType.SELF, block, 1.0)
    }
}

/** @param blocks the five material names in structure order; @param icon material name shown in menus. */
data class Skin(
    val key: String,
    val packId: String,
    val name: String?,
    val blocks: List<String>,
    val icon: String,
    val cost: SkinCost,
    val tags: List<String> = emptyList(),
    /** Sounds and particles played when somebody is teleported to a waystone with this skin. */
    val effects: SkinEffects = SkinEffects.NONE
) {
    /** The block the skin is known by: its default icon, name and SELF cost (the 2nd block, the main one). */
    val ownBlock: String get() = blocks.getOrElse(1) { blocks.firstOrNull().orEmpty() }

    /** The block under a lodestone that builds this skin by hand (the third block). */
    val creationBlock: String get() = blocks.getOrElse(2) { blocks.firstOrNull().orEmpty() }
}

data class SkinPack(
    val id: String,
    val displayName: String,
    val description: String,
    val icon: String,
    val skins: List<Skin>
)
