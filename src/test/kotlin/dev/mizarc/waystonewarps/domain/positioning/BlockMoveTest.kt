package dev.mizarc.waystonewarps.domain.positioning

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlockMoveTest {
    @Test
    fun `moving inside one block is not a change`() {
        assertFalse(BlockMove.changed(10.2, 64.0, -3.9, 10.9, 64.5, -3.1))
    }

    @Test
    fun `crossing a block edge on any axis is a change`() {
        assertTrue(BlockMove.changed(10.9, 64.0, 5.0, 11.0, 64.0, 5.0))
        assertTrue(BlockMove.changed(10.0, 64.9, 5.0, 10.0, 65.0, 5.0))
        assertTrue(BlockMove.changed(10.0, 64.0, 5.0, 10.0, 64.0, 4.99))
    }

    @Test
    fun `negative coordinates round down`() {
        assertFalse(BlockMove.changed(-0.9, 64.0, 0.0, -0.1, 64.0, 0.0))
        assertTrue(BlockMove.changed(-0.1, 64.0, 0.0, 0.1, 64.0, 0.0))
    }
}
