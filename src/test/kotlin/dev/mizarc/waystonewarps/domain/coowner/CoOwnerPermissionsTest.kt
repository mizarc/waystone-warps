package dev.mizarc.waystonewarps.domain.coowner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoOwnerPermissionsTest {
    @Test
    fun theBitValuesAreStoredSoTheyAreFrozen() {
        assertEquals(
            listOf(1, 2, 4, 8, 16, 32, 64),
            CoOwnerPermission.entries.map { it.bit },
            "these numbers are in every database: never change or reuse one"
        )
        assertEquals(
            listOf("ACCESS", "PLAYERS", "RENAME", "ICON", "SKIN", "GROUP", "MOVE"),
            CoOwnerPermission.entries.map { it.name }
        )
    }

    @Test
    fun everyBitIsADistinctPowerOfTwo() {
        val bits = CoOwnerPermission.entries.map { it.bit }
        assertEquals(bits.size, bits.toSet().size)
        for (bit in bits) assertEquals(1, Integer.bitCount(bit), "bit $bit")
    }

    @Test
    fun allIsEverythingAndMatchesTheColumnDefault() {
        // The migrations give every existing co-owner this number
        assertEquals(127, CoOwnerPermissions.ALL.mask)
        assertTrue(CoOwnerPermission.entries.all { CoOwnerPermissions.ALL.has(it) })
        assertEquals(CoOwnerPermission.entries, CoOwnerPermissions.ALL.granted())
    }

    @Test
    fun noneIsEmptyAndHasNothing() {
        assertEquals(0, CoOwnerPermissions.NONE.mask)
        assertTrue(CoOwnerPermissions.NONE.isEmpty)
        assertFalse(CoOwnerPermissions.ALL.isEmpty)
        assertTrue(CoOwnerPermission.entries.none { CoOwnerPermissions.NONE.has(it) })
        assertEquals(emptyList(), CoOwnerPermissions.NONE.granted())
    }

    @Test
    fun withAndWithoutChangeOnlyThatPermissionAndReturnACopy() {
        val one = CoOwnerPermissions.NONE.with(CoOwnerPermission.ICON)
        assertEquals(8, one.mask)
        assertEquals(0, CoOwnerPermissions.NONE.mask, "the original is untouched")
        assertEquals(one, one.with(CoOwnerPermission.ICON), "adding twice changes nothing")
        val most = CoOwnerPermissions.ALL.without(CoOwnerPermission.ICON)
        assertFalse(most.has(CoOwnerPermission.ICON))
        assertEquals(127 - 8, most.mask)
        assertEquals(most, most.without(CoOwnerPermission.ICON), "removing twice changes nothing")
    }

    @Test
    fun withStateAndToggledAreConsistent() {
        val everything = CoOwnerPermission.entries.fold(CoOwnerPermissions.NONE) { current, p -> current.withState(p, true) }
        assertEquals(CoOwnerPermissions.ALL, everything)
        val nothing = CoOwnerPermission.entries.fold(CoOwnerPermissions.ALL) { current, p -> current.withState(p, false) }
        assertEquals(CoOwnerPermissions.NONE, nothing)
        assertEquals(CoOwnerPermissions.of(CoOwnerPermission.SKIN), CoOwnerPermissions.NONE.toggled(CoOwnerPermission.SKIN))
        assertEquals(CoOwnerPermissions.NONE, CoOwnerPermissions.of(CoOwnerPermission.SKIN).toggled(CoOwnerPermission.SKIN))
    }

    @Test
    fun grantedListsTheOnesThatAreOnInDeclaredOrder() {
        val some = CoOwnerPermissions.of(CoOwnerPermission.MOVE, CoOwnerPermission.ACCESS, CoOwnerPermission.SKIN)
        assertEquals(listOf(CoOwnerPermission.ACCESS, CoOwnerPermission.SKIN, CoOwnerPermission.MOVE), some.granted())
    }

    @Test
    fun ofBuildsTheMask() {
        assertEquals(CoOwnerPermissions.NONE, CoOwnerPermissions.of())
        assertEquals(3, CoOwnerPermissions.of(CoOwnerPermission.ACCESS, CoOwnerPermission.PLAYERS).mask)
        assertEquals(CoOwnerPermissions.ALL, CoOwnerPermissions.of(*CoOwnerPermission.entries.toTypedArray()))
    }

    @Test
    fun aMissingStoredValueMeansEverythingAndUnknownBitsAreDropped() {
        assertEquals(CoOwnerPermissions.ALL, CoOwnerPermissions.fromStored(null))
        assertEquals(CoOwnerPermissions(5), CoOwnerPermissions.fromStored(5))
        assertEquals(CoOwnerPermissions.ALL, CoOwnerPermissions.fromStored(255), "bit 128 is not a permission")
        assertEquals(CoOwnerPermissions.NONE, CoOwnerPermissions.fromStored(128))
        assertEquals(CoOwnerPermissions.NONE, CoOwnerPermissions.fromStored(0), "a stored 0 is a real choice: nothing allowed")
    }

    @Test
    fun namesFromTheConfigAreMatchedWithoutCaseAndUnknownOnesAreReturned() {
        val parsed = CoOwnerPermissions.fromNames(listOf("rename", " Icon ", "FLY", "", "move"))
        assertEquals(CoOwnerPermissions.of(CoOwnerPermission.RENAME, CoOwnerPermission.ICON, CoOwnerPermission.MOVE), parsed.permissions)
        assertEquals(listOf("FLY"), parsed.unknown)
    }

    @Test
    fun anEmptyListOfNamesIsNoPermissionsAndAllMeansEverything() {
        assertEquals(CoOwnerPermissions.NONE, CoOwnerPermissions.fromNames(emptyList()).permissions)
        assertEquals(CoOwnerPermissions.ALL, CoOwnerPermissions.fromNames(listOf("all")).permissions)
        assertEquals(CoOwnerPermissions.ALL, CoOwnerPermissions.fromNames(CoOwnerPermission.entries.map { it.name }).permissions)
    }
}
