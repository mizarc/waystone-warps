package dev.mizarc.waystonewarps.domain.warps

import dev.mizarc.waystonewarps.domain.positioning.Position3D
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/** Three hits within ten seconds break a waystone; the count is worked out from timestamps, with no timer thread. */
class WarpBreakHitTest {
    private fun warp() = Warp(UUID.randomUUID(), UUID.randomUUID(), Position3D(0, 0, 0), "W", "STONE")

    @Test
    fun hitsCountDownInsideTheWindow() {
        val warp = warp()
        assertEquals(2, warp.registerBreakHit(1_000))
        assertEquals(1, warp.registerBreakHit(4_000))
        assertEquals(0, warp.registerBreakHit(9_999))
    }

    @Test
    fun theCountStartsOverTenSecondsAfterTheFirstHit() {
        val warp = warp()
        warp.registerBreakHit(1_000)
        warp.registerBreakHit(2_000)
        assertEquals(2, warp.registerBreakHit(11_000), "the window opened at 1000 and is over at 11000")
        assertEquals(1, warp.registerBreakHit(12_000))
    }

    @Test
    fun aClockThatStartsAtZeroStillWorks() {
        val warp = warp()
        assertEquals(2, warp.registerBreakHit(0))
        assertEquals(1, warp.registerBreakHit(500))
    }

    @Test
    fun aCopyKeepsTheWindow() {
        val warp = warp()
        warp.registerBreakHit(5_000)
        val copy = warp.copy()
        assertEquals(1, copy.registerBreakHit(6_000))
    }
}
