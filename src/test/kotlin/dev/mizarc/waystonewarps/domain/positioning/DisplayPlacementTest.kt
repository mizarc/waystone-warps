package dev.mizarc.waystonewarps.domain.positioning

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DisplayPlacementTest {
    @Test
    fun `the block displays and the hologram of a waystone are near it`() {
        // Block displays start one block below the waystone, the hologram floats at +1.5 above it
        assertTrue(DisplayPlacement.isNearWaystone(10, 64, -5, 10.0, 63.0, -5.0))
        assertTrue(DisplayPlacement.isNearWaystone(10, 64, -5, 10.5, 65.5, -4.5))
    }

    @Test
    fun `a display that is further away is not`() {
        assertFalse(DisplayPlacement.isNearWaystone(10, 64, -5, 14.5, 64.0, -4.5))
        assertFalse(DisplayPlacement.isNearWaystone(10, 64, -5, 10.5, 64.0, -9.5))
        assertFalse(DisplayPlacement.isNearWaystone(10, 64, -5, 10.5, 80.0, -4.5))
        assertFalse(DisplayPlacement.isNearWaystone(10, 64, -5, 10.5, 50.0, -4.5))
    }
}
