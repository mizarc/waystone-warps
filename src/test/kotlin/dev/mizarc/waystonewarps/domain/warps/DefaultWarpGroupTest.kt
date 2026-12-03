package dev.mizarc.waystonewarps.domain.warps

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DefaultWarpGroupTest {
    private fun group(name: String) = WarpGroup(UUID.randomUUID(), UUID.randomUUID(), name)

    private val travel = group("Travel")
    private val farms = group("Farms")
    private val groups = listOf(travel, farms)

    @Test
    fun `blank setting means no default group`() {
        assertNull(DefaultWarpGroup.resolve("", groups))
        assertNull(DefaultWarpGroup.resolve("   ", groups))
    }

    @Test
    fun `finds a group by name ignoring case`() {
        assertEquals(travel, DefaultWarpGroup.resolve("travel", groups))
        assertEquals(farms, DefaultWarpGroup.resolve("  FARMS ", groups))
    }

    @Test
    fun `colour codes in the setting or the group name are ignored`() {
        assertEquals(travel, DefaultWarpGroup.resolve("&6Travel", groups))
        // Group names are stored with real colour codes (section signs)
        val nether = group("\u00a7cNether")
        assertEquals(nether, DefaultWarpGroup.resolve("nether", listOf(nether)))
    }

    @Test
    fun `unknown name and empty group list give null`() {
        assertNull(DefaultWarpGroup.resolve("Mines", groups))
        assertNull(DefaultWarpGroup.resolve("Travel", emptyList()))
    }
}
