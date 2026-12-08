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
    val effects: SkinEffects = SkinEffects.NONE,
    /**
     * Which of the five blocks (0-based) is the skin's MAIN block: the full block at the lodestone spot. When set, that
     * block is what the skin is known by: its default icon and name, what a SELF skin costs, and the block under the
     * lodestone that builds it. Null keeps the original rules (first block for icon, name and cost; third block for
     * building), so packs written before `main_slot` existed behave as they always did.
     */
    val mainSlot: Int? = null
) {
    /** The block the skin is known by: its default icon, name and SELF cost. */
    val ownBlock: String get() = blocks.getOrElse(mainSlot ?: 0) { blocks.firstOrNull().orEmpty() }

    /** The block under a lodestone that builds this skin by hand. */
    val creationBlock: String get() = blocks.getOrElse(mainSlot ?: 2) { blocks.firstOrNull().orEmpty() }
}

data class SkinPack(
    val id: String,
    val displayName: String,
    val description: String,
    val icon: String,
    val skins: List<Skin>
)
