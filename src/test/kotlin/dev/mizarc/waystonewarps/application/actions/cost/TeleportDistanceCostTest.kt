package dev.mizarc.waystonewarps.application.actions.cost

import kotlin.test.Test
import kotlin.test.assertEquals

class TeleportDistanceCostTest {
    @Test
    fun overworldDistanceIsPlainDistance() {
        assertEquals(5000.0, TeleportDistanceCost.distance(0.0, 0.0, 1.0, 3000.0, 4000.0, 1.0))
    }

    @Test
    fun netherCoordinatesCountEightTimesAsFar() {
        // 1000 in the overworld to 200 in the nether is 1000 to 1600, so 600 apart
        assertEquals(600.0, TeleportDistanceCost.distance(1000.0, 0.0, 1.0, 200.0, 0.0, 8.0), 1e-9)
        // The same trip inside the nether is eight times longer than it would be in the overworld
        assertEquals(8000.0, TeleportDistanceCost.distance(0.0, 0.0, 8.0, 1000.0, 0.0, 8.0), 1e-9)
    }

    @Test
    fun costRoundsToTheNearestWholeNumber() {
        // ratio = sqrt(2500 / 10000) = 0.5, so 1 + 29 * 0.5 = 15.5 rounds up to 16
        assertEquals(16, TeleportDistanceCost.cost(2500.0, 1, 30, 10000.0))
        // ratio = sqrt(1600 / 10000) = 0.4, so 1 + 29 * 0.4 = 12.6 rounds to 13, where truncating would give 12
        assertEquals(13, TeleportDistanceCost.cost(1600.0, 1, 30, 10000.0))
    }

    @Test
    fun costStaysBetweenTheMinimumAndMaximum() {
        assertEquals(1, TeleportDistanceCost.cost(0.0, 1, 30, 10000.0))
        assertEquals(30, TeleportDistanceCost.cost(1_000_000.0, 1, 30, 10000.0))
    }

    @Test
    fun badSettingsDoNotCrash() {
        assertEquals(30, TeleportDistanceCost.cost(500.0, 1, 30, 0.0))
        // A maximum below the minimum is treated as the minimum
        assertEquals(10, TeleportDistanceCost.cost(500.0, 10, 5, 10000.0))
    }
}
