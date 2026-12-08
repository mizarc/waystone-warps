package dev.mizarc.waystonewarps.domain.audit

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuditFilterTest {
    private val warpId = UUID.fromString("0a1b2c3d-1111-2222-3333-444455556666")
    private val owner = UUID.randomUUID()
    private val actor = UUID.randomUUID()
    private val entry = AuditEntry(UUID.randomUUID(), Instant.EPOCH, AuditAction.MOVE, warpId, "Home", "w: 1, 2, 3", owner, actor, "")

    @Test
    fun aFilterWithNothingSetMatchesEverything() {
        assertTrue(AuditFilter.ALL.matches(entry))
    }

    @Test
    fun everySetFieldMustMatch() {
        assertTrue(AuditFilter(warpId = warpId).matches(entry))
        assertFalse(AuditFilter(warpId = UUID.randomUUID()).matches(entry))
        assertTrue(AuditFilter(warpIdPrefix = "0a1b2c").matches(entry))
        assertFalse(AuditFilter(warpIdPrefix = "ffff").matches(entry))
        assertTrue(AuditFilter(playerId = owner).matches(entry), "the owner")
        assertTrue(AuditFilter(playerId = actor).matches(entry), "the one who acted")
        assertFalse(AuditFilter(playerId = UUID.randomUUID()).matches(entry))
        assertFalse(AuditFilter(warpId = warpId, playerId = UUID.randomUUID()).matches(entry), "all conditions count")
    }

    @Test
    fun anIdPrefixIsLowerCasedAndTrimmed() {
        assertEquals("0a1b2c3d", AuditFilter.byIdPrefix("  0A1B2C3D ")?.warpIdPrefix)
        assertNotNull(AuditFilter.byIdPrefix("0a1b-2c"))
    }

    @Test
    fun textThatCannotStartAnIdIsRefused() {
        assertNull(AuditFilter.byIdPrefix("0a1"), "too short")
        assertNull(AuditFilter.byIdPrefix("0a1b2c3d-1111-2222-3333-444455556666x"), "too long")
        assertNull(AuditFilter.byIdPrefix("steve"), "not hexadecimal")
        assertNull(AuditFilter.byIdPrefix("0a1%"), "a wildcard")
        assertNull(AuditFilter.byIdPrefix("0a_b"), "a wildcard")
        assertNull(AuditFilter.byIdPrefix(""))
    }
}
