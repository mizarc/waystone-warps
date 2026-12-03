package dev.mizarc.waystonewarps.domain.skins

import dev.mizarc.waystonewarps.domain.skins.FormButtonKind.*
import kotlin.test.Test
import kotlin.test.assertEquals

class SkinFormLayoutTest {
    private fun kinds(entries: Int, page: Int, search: Boolean = false) =
        SkinFormLayout.layout(entries, page, searchSlot = search).map { it.kind }
    private fun entryIndexes(entries: Int, page: Int) =
        SkinFormLayout.layout(entries, page).mapNotNull { it.entryIndex }

    @Test
    fun pageCounts() {
        assertEquals(1, SkinFormLayout.pageCount(0))
        assertEquals(1, SkinFormLayout.pageCount(21))
        assertEquals(2, SkinFormLayout.pageCount(22))
        assertEquals(3, SkinFormLayout.pageCount(43))
    }

    @Test
    fun onePageHasOnlyBackThenEntries() {
        assertEquals(listOf(BACK, ENTRY, ENTRY, ENTRY), kinds(3, 0))
        assertEquals(listOf(BACK), kinds(0, 0))
    }

    @Test
    fun firstPageOfManyOffersNextAtBothEnds() {
        val k = kinds(22, 0)
        assertEquals(BACK, k.first())
        assertEquals(NEXT, k[1])
        assertEquals(NEXT, k.last())
        assertEquals(21, k.count { it == ENTRY })
        assertEquals((0..20).toList(), entryIndexes(22, 0))
    }

    @Test
    fun lastPageOffersPreviousAtBothEnds() {
        assertEquals(listOf(BACK, PREV, ENTRY, PREV), kinds(22, 1))
        assertEquals(listOf(21), entryIndexes(22, 1))
    }

    @Test
    fun middlePageOffersBothAtBothEnds() {
        val k = kinds(50, 1)
        assertEquals(listOf(BACK, PREV, NEXT), k.take(3))
        assertEquals(listOf(PREV, NEXT), k.takeLast(2))
        assertEquals((21..41).toList(), entryIndexes(50, 1))
    }

    @Test
    fun searchSlotComesRightAfterBack() {
        assertEquals(listOf(BACK, SEARCH, ENTRY), kinds(1, 0, search = true))
        assertEquals(listOf(BACK, SEARCH, NEXT), kinds(30, 0, search = true).take(3))
    }

    @Test
    fun outOfRangePageIsClamped() {
        assertEquals(entryIndexes(22, 1), entryIndexes(22, 9))
        assertEquals(entryIndexes(22, 0), entryIndexes(22, -3))
    }

    @Test
    fun everyEntryAppearsOnExactlyOnePage() {
        val seen = (0 until SkinFormLayout.pageCount(100)).flatMap { entryIndexes(100, it) }
        assertEquals((0 until 100).toList(), seen)
    }
}
