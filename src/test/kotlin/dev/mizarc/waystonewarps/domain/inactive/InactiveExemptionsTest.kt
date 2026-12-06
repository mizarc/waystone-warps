package dev.mizarc.waystonewarps.domain.inactive

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InactiveExemptionsTest {
    private val id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
    private val other = UUID.randomUUID()
    private val names = mapOf("Notch" to other)

    private fun resolve(vararg entries: String) = InactiveExemptions.resolve(entries.toList()) { names[it] }

    @Test
    fun aUuidIsTakenAsItIsWithOrWithoutDashes() {
        assertEquals(setOf(id), resolve("069a79f4-44e9-4726-a5be-fca90e38aaf5").ids)
        assertEquals(setOf(id), resolve("069A79F444E94726A5BEFCA90E38AAF5").ids)
    }

    @Test
    fun aNameIsLookedUp() {
        assertEquals(setOf(other), resolve("Notch").ids)
    }

    @Test
    fun unknownEntriesAreReportedAndBlanksSkipped() {
        val result = resolve("Nobody", "  ", "Notch", " 12345 ")
        assertEquals(setOf(other), result.ids)
        assertEquals(listOf("Nobody", "12345"), result.unresolved)
    }

    @Test
    fun anEmptyListResolvesToNothing() {
        val result = resolve()
        assertTrue(result.ids.isEmpty() && result.unresolved.isEmpty())
    }
}
