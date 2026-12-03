package dev.mizarc.waystonewarps.domain.skins

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkinMenuLayoutTest {
    @Test
    fun rowsRoundUpWithinBounds() {
        assertEquals(1, SkinMenuLayout.rows(0))
        assertEquals(1, SkinMenuLayout.rows(1))
        assertEquals(1, SkinMenuLayout.rows(7))
        assertEquals(2, SkinMenuLayout.rows(8))
        assertEquals(3, SkinMenuLayout.rows(15))
        assertEquals(6, SkinMenuLayout.rows(42))
        assertEquals(6, SkinMenuLayout.rows(43))
        assertEquals(6, SkinMenuLayout.rows(500))
    }

    @Test
    fun pagesOnlyAboveFortyTwo() {
        assertEquals(1, SkinMenuLayout.pageCount(0))
        assertEquals(1, SkinMenuLayout.pageCount(42))
        assertEquals(2, SkinMenuLayout.pageCount(43))
        assertEquals(2, SkinMenuLayout.pageCount(84))
        assertEquals(3, SkinMenuLayout.pageCount(85))
        assertEquals(0, SkinMenuLayout.pageOf(41))
        assertEquals(1, SkinMenuLayout.pageOf(42))
    }

    @Test
    fun entryRangeCoversLastPartialPage() {
        assertEquals(0..41, SkinMenuLayout.entryRange(50, 0))
        assertEquals(42..49, SkinMenuLayout.entryRange(50, 1))
        assertTrue(SkinMenuLayout.entryRange(50, 2).isEmpty())
        assertTrue(SkinMenuLayout.entryRange(50, -1).isEmpty())
    }

    @Test
    fun entriesSitInColumnsTwoToEight() {
        assertEquals(2, SkinMenuLayout.columnOf(0))
        assertEquals(8, SkinMenuLayout.columnOf(6))
        assertEquals(2, SkinMenuLayout.columnOf(7))
        assertEquals(1, SkinMenuLayout.rowOf(7))
        assertEquals(5, SkinMenuLayout.rowOf(41))
    }

    @Test
    fun searchNeverShrinksTheNavigationColumn() {
        assertEquals(3, SkinMenuLayout.rowsFor(0, searchActive = false))
        assertEquals(3, SkinMenuLayout.rowsFor(7, searchActive = false))
        assertEquals(4, SkinMenuLayout.rowsFor(0, searchActive = true))
        assertEquals(4, SkinMenuLayout.rowsFor(7, searchActive = true))
        assertEquals(5, SkinMenuLayout.rowsFor(29, searchActive = true))
        assertEquals(6, SkinMenuLayout.rowsFor(100, searchActive = true))
    }

    @Test
    fun navigationButtonsAlwaysFitAndNeverCollide() {
        for (entries in listOf(0, 1, 7, 8, 15, 30, 42, 43, 200)) for (active in listOf(false, true)) {
            val rows = SkinMenuLayout.rowsFor(entries, active)
            val paged = SkinMenuLayout.pageCount(entries) > 1
            val nav = SkinMenuLayout.navRows(rows, paged, active)
            val used = listOfNotNull(nav.back, nav.search, nav.clear, nav.tooltip) +
                (if (paged) listOf(rows - 2, rows - 1) else emptyList())
            assertEquals(used.size, used.toSet().size, "collision for $entries/$active")
            assertTrue(used.all { it in 0 until rows }, "outside the menu for $entries/$active")
            assertEquals(active, nav.clear != null)
        }
    }

    @Test
    fun tooltipFitsWheneverThereIsRoomForIt() {
        assertEquals(2, SkinMenuLayout.navRows(3, paged = false, searchActive = false).tooltip)
        assertEquals(3, SkinMenuLayout.navRows(4, paged = false, searchActive = true).tooltip)
        assertEquals(3, SkinMenuLayout.navRows(6, paged = true, searchActive = true).tooltip)
    }
}
