package dev.mizarc.waystonewarps.interaction.utils

import dev.mizarc.waystonewarps.application.testWarp
import dev.mizarc.waystonewarps.domain.warps.WarpNames
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Favourites go to the top of the waystone list, then everything else, each part alphabetical. */
class WarpSortingTest {
    private val owner = UUID.randomUUID()

    @Test
    fun favouritesComeFirstAndEachPartIsAlphabetical() {
        val zed = testWarp(owner, "Zed")
        val apple = testWarp(owner, "Apple")
        val mango = testWarp(owner, "Mango")
        val berry = testWarp(owner, "Berry")
        val sorted = sortFavouritesFirst(listOf(zed, apple, mango, berry), setOf(mango.id, zed.id))
        assertEquals(listOf("Mango", "Zed", "Apple", "Berry"), sorted.map { it.name })
    }

    @Test
    fun capitalisationAndColourCodesDoNotChangeTheOrder() {
        val lower = testWarp(owner, "apple")
        val coloured = testWarp(owner, WarpNames.fromTyped("&cBanana"))
        val upper = testWarp(owner, "CHERRY")
        val sorted = sortFavouritesFirst(listOf(upper, coloured, lower), emptySet())
        assertEquals(listOf("apple", "Banana", "CHERRY"), sorted.map { WarpNames.plain(it.name) })
    }

    @Test
    fun aWarpListedTwiceAppearsOnce() {
        val warp = testWarp(owner, "Home")
        assertEquals(1, sortFavouritesFirst(listOf(warp, warp), setOf(warp.id)).size)
        assertEquals(1, sortFavouritesFirst(listOf(warp, warp), emptySet()).size)
    }

    @Test
    fun aFavouriteThatIsNotInTheListIsIgnored() {
        val warp = testWarp(owner, "Home")
        assertEquals(listOf(warp.id), sortFavouritesFirst(listOf(warp), setOf(UUID.randomUUID())).map { it.id })
    }

    @Test
    fun anEmptyListStaysEmpty() {
        assertTrue(sortFavouritesFirst(emptyList(), setOf(UUID.randomUUID())).isEmpty())
    }
}
