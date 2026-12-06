package dev.mizarc.waystonewarps.domain.trash

import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermission
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrashCodecTest {
    private val a = UUID.randomUUID()
    private val b = UUID.randomUUID()

    @Test
    fun coOwnersKeepTheirPermissions() {
        val list = listOf(
            ArchivedCoOwner(a, CoOwnerPermissions.of(CoOwnerPermission.ICON, CoOwnerPermission.MOVE)),
            ArchivedCoOwner(b, CoOwnerPermissions.NONE)
        )
        assertEquals(list, TrashCodec.decodeCoOwners(TrashCodec.encodeCoOwners(list)))
    }

    @Test
    fun whitelistAndDiscoveriesRoundTrip() {
        assertEquals(listOf(a, b), TrashCodec.decodeWhitelist(TrashCodec.encodeWhitelist(listOf(a, b))))
        val discoveries = listOf(
            ArchivedDiscovery(a, Instant.ofEpochMilli(1_700_000_000_123), Instant.ofEpochMilli(1_700_000_999_000), true),
            ArchivedDiscovery(b, Instant.ofEpochMilli(5), Instant.ofEpochMilli(5), false)
        )
        assertEquals(discoveries, TrashCodec.decodeDiscoveries(TrashCodec.encodeDiscoveries(discoveries)))
    }

    @Test
    fun emptyAndMissingTextReadAsEmptyLists() {
        assertTrue(TrashCodec.decodeCoOwners(null).isEmpty())
        assertTrue(TrashCodec.decodeWhitelist("").isEmpty())
        assertTrue(TrashCodec.decodeDiscoveries("  ").isEmpty())
        assertEquals("", TrashCodec.encodeWhitelist(emptyList()))
    }

    @Test
    fun aDamagedPieceIsSkippedAndTheRestStillLoads() {
        assertEquals(listOf(a), TrashCodec.decodeWhitelist("nonsense,$a,,"))
        assertEquals(listOf(a), TrashCodec.decodeCoOwners("x:1,$a:${CoOwnerPermissions.ALL.mask}").map { it.playerId })
        assertEquals(1, TrashCodec.decodeDiscoveries("$a:abc:1:0,$b:10:20:1").size)
    }

    @Test
    fun aCoOwnerWithoutAMaskGetsEverything() {
        assertEquals(CoOwnerPermissions.ALL, TrashCodec.decodeCoOwners("$a").single().permissions)
    }

    @Test
    fun theTimeStampSortsAsTextLikeANumber() {
        val early = TrashCodec.stamp(Instant.ofEpochMilli(999))
        val late = TrashCodec.stamp(Instant.ofEpochMilli(1_000))
        assertEquals(13, early.length)
        assertTrue(early < late)
    }
}
