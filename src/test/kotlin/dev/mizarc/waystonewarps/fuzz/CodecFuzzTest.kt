package dev.mizarc.waystonewarps.fuzz

import dev.mizarc.waystonewarps.application.actions.cost.PaidCosts
import dev.mizarc.waystonewarps.application.results.PaymentCost
import dev.mizarc.waystonewarps.domain.coowner.CoOwnerPermissions
import dev.mizarc.waystonewarps.domain.trash.ArchivedCoOwner
import dev.mizarc.waystonewarps.domain.trash.ArchivedDiscovery
import dev.mizarc.waystonewarps.domain.trash.TrashCodec
import dev.mizarc.waystonewarps.infrastructure.services.teleportation.CostType
import java.time.Instant
import java.util.Random
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Seeded random input for PaidCosts and TrashCodec: round trips hold, damaged text reads as missing and never throws. */
class CodecFuzzTest {
    private fun uuid(r: Random) = UUID(r.nextLong(), r.nextLong())
    private val noBar = HOSTILE.filter { it != '|' }

    private fun cost(r: Random) = PaymentCost(
        CostType.entries[r.nextInt(CostType.entries.size)],
        randomText(r, noBar, 20),
        if (r.nextBoolean()) null else randomText(r, noBar, 12).ifEmpty { "m" },
        listOf(Double.MIN_VALUE, 1e300, 1.0, r.nextDouble() * 1e6 + 1e-9, (r.nextInt(5000) + 1).toDouble())[r.nextInt(5)],
        if (r.nextBoolean()) null else r.nextInt()
    )

    @Test fun aPaidCostSurvivesEncodeAndDecodeWithItsPayer() {
        forEachSeed(300) { random, seed ->
            val c = cost(random); val payer = if (random.nextBoolean()) uuid(random) else null
            val text = PaidCosts.encode(c, payer)
            assertEquals(c, PaidCosts.decode(text), "seed=$seed text=${text.escaped()}")
            assertEquals(payer, PaidCosts.payerOf(text), "seed=$seed payer text=${text.escaped()}")
        }
    }

    @Test fun damagedCostTextNeverThrowsAndAnythingItReadsIsReadAgainTheSame() {
        forEachSeed(500) { random, seed ->
            val good = PaidCosts.encode(cost(random), if (random.nextBoolean()) uuid(random) else null)
            val cut = random.nextInt(good.length + 1)
            val text = when (random.nextInt(3)) {
                0 -> good.substring(0, cut)
                1 -> good.substring(0, cut) + randomText(random, "|ITEMONYXP0123456789.-:eE \n", 6) + good.substring(cut)
                else -> randomText(random, "|ITEMONYXP0123456789.-:eE \n", 30)
            }
            val read = PaidCosts.decode(text)
            PaidCosts.payerOf(text)
            if (read != null) {
                assertTrue(read.amount > 0.0, "non-positive amount read: " + why(seed, text))
                assertEquals(read, PaidCosts.decode(PaidCosts.encode(read)), "not stable: " + why(seed, text))
            }
        }
        assertNull(PaidCosts.decode(PaidCosts.NOTHING))
        assertNull(PaidCosts.decode(null))
    }

    private fun coOwners(r: Random) = List(r.nextInt(5)) { ArchivedCoOwner(uuid(r), CoOwnerPermissions(r.nextInt() and CoOwnerPermissions.ALL.mask)) }
    private fun discoveries(r: Random) = List(r.nextInt(5)) {
        ArchivedDiscovery(uuid(r), Instant.ofEpochMilli(r.nextLong() % 4_000_000_000_000L), Instant.ofEpochMilli(r.nextLong() % 4_000_000_000_000L), r.nextBoolean())
    }

    @Test fun trashListsSurviveEncodeAndDecode() {
        forEachSeed(200) { random, seed ->
            val owners = coOwners(random); val white = List(random.nextInt(5)) { uuid(random) }; val found = discoveries(random)
            assertEquals(owners, TrashCodec.decodeCoOwners(TrashCodec.encodeCoOwners(owners)), "co-owners seed=$seed")
            assertEquals(white, TrashCodec.decodeWhitelist(TrashCodec.encodeWhitelist(white)), "whitelist seed=$seed")
            assertEquals(found, TrashCodec.decodeDiscoveries(TrashCodec.encodeDiscoveries(found)), "discoveries seed=$seed")
        }
    }

    @Test fun oneDamagedPieceNeverHidesTheGoodOnesAroundIt() {
        forEachSeed(200) { random, seed ->
            val junk = randomText(random, "xyz!? \t", 8)
            val a = uuid(random); val b = uuid(random)
            assertEquals(listOf(a, b), TrashCodec.decodeWhitelist("$a,$junk,$b"), "whitelist seed=$seed junk=${junk.escaped()}")
            val owners = coOwners(random)
            val text = TrashCodec.encodeCoOwners(owners)
            assertEquals(owners, TrashCodec.decodeCoOwners("$junk,$text,$junk"), "co-owners seed=$seed junk=${junk.escaped()}")
            val found = discoveries(random)
            assertEquals(found, TrashCodec.decodeDiscoveries("$junk,${TrashCodec.encodeDiscoveries(found)},$junk"), "discoveries seed=$seed")
            val noise = randomText(random, "0123456789abcdef-:, \n", 60)
            TrashCodec.decodeCoOwners(noise); TrashCodec.decodeWhitelist(noise); TrashCodec.decodeDiscoveries(noise); TrashCodec.decodeDiscoveries(null)
        }
    }

    @Test fun theStampIsThirteenDigitsAndSortsLikeTheTime() {
        forEachSeed(300) { random, seed ->
            val x = (random.nextLong() and Long.MAX_VALUE) % 9_999_999_999_999L; val y = (random.nextLong() and Long.MAX_VALUE) % 9_999_999_999_999L
            val sx = TrashCodec.stamp(Instant.ofEpochMilli(x)); val sy = TrashCodec.stamp(Instant.ofEpochMilli(y))
            assertTrue(sx.length == 13 && sx.all { it.isDigit() }, "seed=$seed x=$x stamp=$sx")
            assertEquals(x.compareTo(y).coerceIn(-1, 1), sx.compareTo(sy).coerceIn(-1, 1), "order seed=$seed x=$x y=$y")
            assertEquals("0000000000000", TrashCodec.stamp(Instant.ofEpochMilli(-x)), "negative seed=$seed x=$x")
        }
    }
}
