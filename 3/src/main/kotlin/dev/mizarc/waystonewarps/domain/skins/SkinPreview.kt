package dev.mizarc.waystonewarps.domain.skins

/** What the cost slot of the preview menu shows. */
enum class CostSlot {
    /** Nothing: the skin costs nothing here. */
    NONE,
    /** The cost item itself, in the amount it costs. */
    ITEM,
    /** A paper naming the skin with the cost as lore: for experience, money, or more than one stack of items. */
    PAPER
}

/**
 * Rules and geometry for the skin menu's click handling and preview menu (milestone 2).
 * The preview is one chest row: back, border, the five blocks in structure order, border, cost slot.
 * All columns are 0-based.
 */
object SkinPreview {
    const val BACK_COLUMN = 0
    const val FIRST_BLOCK_COLUMN = 2
    const val BLOCK_COUNT = 5
    const val COST_COLUMN = 8
    val BORDER_COLUMNS = listOf(1, 7)

    /** Column of the block at [index] (0 until [BLOCK_COUNT]) in structure order. */
    fun blockColumn(index: Int): Int = FIRST_BLOCK_COLUMN + index

    /**
     * Whether applying a skin should ask the player to confirm first. [free] is true where nothing is charged
     * (creative mode). Free skins apply straight away.
     */
    fun needsConfirmation(cost: SkinCost, free: Boolean): Boolean = !free && cost.type != SkinCostType.FREE

    /**
     * What the preview shows in its cost slot.
     * @param maxStack the stack size of the cost item (ignored for costs that are not items).
     */
    fun costSlot(cost: SkinCost, free: Boolean, maxStack: Int): CostSlot {
        if (free) return CostSlot.NONE
        return when (cost.type) {
            SkinCostType.FREE -> CostSlot.NONE
            SkinCostType.XP_LEVELS, SkinCostType.XP_POINTS, SkinCostType.MONEY -> CostSlot.PAPER
            SkinCostType.SELF, SkinCostType.ITEM ->
                if (cost.amount <= maxStack.coerceAtLeast(1)) CostSlot.ITEM else CostSlot.PAPER
        }
    }
}
