package com.example.rideassistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RideRecoveryTest {
    private fun checkpoint(moving: Long = 10_000, fix: Long = 70_000, wall: Long = 0, fuel: Double? = 0.4) = CheckpointEntity(
        armedAtMs = 1000, movingSinceMs = moving, rideStartWallMs = wall, lastFixMs = fix,
        distanceKm = 12.5, averageKmh = 42.0, topKmh = 88.0, fuelLitres = fuel, fuelPrice = 111f,
        fuelModel = 1, settledKm = 0.0, settledLitres = 0.0, savedAtWallMs = 0,
    )

    @Test
    fun aRideThatNeverMovedCannotBeRecovered() {
        assertNull(RideRecovery.recover(checkpoint(moving = 0), 100_000, 5_000_000))
    }

    @Test
    fun aFixBeforeMovementCannotBeRecovered() {
        assertNull(RideRecovery.recover(checkpoint(moving = 10_000, fix = 9_999), 100_000, 5_000_000))
    }

    @Test
    fun durationRunsFromFirstMovementToLastFix() {
        val r = RideRecovery.recover(checkpoint(wall = 4_000_000), 100_000, 5_000_000)!!
        assertEquals(60_000L, r.totals.durationMs)
        assertEquals(12.5, r.totals.distanceKm, 0.0)
        assertEquals(42.0, r.totals.averageKmh, 0.0)
        assertEquals(88.0, r.totals.topKmh, 0.0)
        val ride = r.ride!!
        assertEquals(4_000_000L, ride.startWallMs)
        assertEquals(4_060_000L, ride.endWallMs)
        assertEquals(0, ride.route.size)
        assertEquals(0.4, ride.fuelLitres!!, 0.0)
    }

    @Test
    fun unknownWallStartIsRebuiltFromTheMonotonicClock() {
        val r = RideRecovery.recover(checkpoint(wall = 0), elapsedNowMs = 100_000, wallNowMs = 5_000_000)!!
        assertEquals(5_000_000L - 90_000L, r.ride!!.startWallMs)
    }

    @Test
    fun aClockResetByRebootGivesTotalsButNoRide() {
        // The last fix is later than "now" on the monotonic clock: the device rebooted.
        val r = RideRecovery.recover(checkpoint(wall = 0), elapsedNowMs = 50_000, wallNowMs = 5_000_000)!!
        assertNotNull(r.totals)
        assertNull(r.ride)
    }
}
