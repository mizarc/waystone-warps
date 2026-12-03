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
}
