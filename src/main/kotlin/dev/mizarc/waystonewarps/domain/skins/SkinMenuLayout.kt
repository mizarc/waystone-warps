package dev.mizarc.waystonewarps.domain.skins

/**
 * Chest-menu geometry for the skin/pack lists. Column 0 is the nav column, column 1 the border,
 * columns 2-8 hold 7 entries per row. Up to 42 entries fit one menu; beyond that every page is a full 6 rows.
 * All row/column values are 0-based.
 */
object SkinMenuLayout {
    const val ENTRY_COLUMNS = 7
    const val FIRST_ENTRY_COLUMN = 2
    const val MAX_ROWS = 6
    const val PAGE_SIZE = ENTRY_COLUMNS * MAX_ROWS

    fun rows(entries: Int): Int =
        if (entries > PAGE_SIZE) MAX_ROWS else ((entries + ENTRY_COLUMNS - 1) / ENTRY_COLUMNS).coerceIn(1, MAX_ROWS)

    fun pageCount(entries: Int): Int =
        if (entries <= 0) 1 else (entries + PAGE_SIZE - 1) / PAGE_SIZE

    fun pageOf(entryIndex: Int): Int = entryIndex.coerceAtLeast(0) / PAGE_SIZE

    /** Indices of the entries shown on [page] (empty if the page is out of range). */
    fun entryRange(entries: Int, page: Int): IntRange {
        val start = page * PAGE_SIZE
        if (page < 0 || start >= entries) return IntRange.EMPTY
        return start until minOf(entries, start + PAGE_SIZE)
    }

    /** Row of the entry at [indexInPage] (0 until PAGE_SIZE). */
    fun rowOf(indexInPage: Int): Int = indexInPage / ENTRY_COLUMNS

    /** Column of the entry at [indexInPage]. */
    fun columnOf(indexInPage: Int): Int = FIRST_ENTRY_COLUMN + indexInPage % ENTRY_COLUMNS

    /**
     * Rows for a list menu that also has a search button. The navigation column holds back, search, clear (only
     * while a search is active) and the tooltip, so the menu is at least 3 rows tall, or 4 while searching. A
     * chest menu silently drops buttons that do not fit, so a narrow result must never shrink below that.
     */
    fun rowsFor(entries: Int, searchActive: Boolean): Int =
        rows(entries).coerceAtLeast(if (searchActive) 4 else 3)

    /**
     * Rows of the navigation column (column 0) buttons. [clear] is null unless a search is active; [tooltip] is null
     * if there is no room left for it (on paged menus the last two rows belong to previous/next).
     */
    data class NavRows(val back: Int, val search: Int, val clear: Int?, val tooltip: Int?)

    fun navRows(rows: Int, paged: Boolean, searchActive: Boolean): NavRows {
        val clear = if (searchActive) 2 else null
        val free = if (searchActive) 3 else 2
        val limit = if (paged) rows - 2 else rows
        return NavRows(back = 0, search = 1, clear = clear, tooltip = free.takeIf { it < limit })
    }
}
