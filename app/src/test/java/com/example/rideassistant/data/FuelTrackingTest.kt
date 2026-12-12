package com.example.rideassistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class FuelTrackingTest {
    private val settings = FuelSettings()
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = 86_400_000L

    @Test
    fun defaultsAreTheJavaOnes() {
        assertEquals(62.5f, settings.economyKmpl)
        assertEquals(55f, settings.fastKmpl)
        assertEquals(111f, settings.pricePerL)
        assertEquals(30f, settings.reminderKm)
    }

    @Test
    fun nothingIsTrackedUntilATankLevelExists() {
        val ledger = FuelTracking.recordSegment(FuelLedger(), 5.0, 0.1)
        assertNull(ledger.remainingL)
        assertEquals(0f, ledger.kmSinceRefill)
        assertFalse(FuelTracking.needsRefill(ledger, settings))
    }

    @Test
    fun refillWithNoLevelStartsFromTheStartingFuel() {
        val ledger = FuelTracking.logRefill(FuelLedger(), added = 5.0, startingFuel = 1.5, nowMs = 1000)
        assertEquals(6.5f, ledger.remainingL!!, 1e-6f)
        assertEquals(5f, ledger.lastRefillL)
        assertEquals(1000L, ledger.refillAtMs)
        assertEquals(0f, ledger.kmSinceRefill)
    }

    @Test
    fun refillIsLimitedByCapacity() {
        val full = FuelLedger(remainingL = 8f, capacityL = 10f)
        assertEquals(10f, FuelTracking.logRefill(full, 5.0, 0.0, 1).remainingL!!, 1e-6f)
    }

    @Test
    fun aRefillResetsTheTankBaseline() {
        val used = FuelLedger(remainingL = 3f, refillAtMs = 5, kmSinceRefill = 90f, litresSinceRefill = 1.5f)
        val refilled = FuelTracking.logRefill(used, 4.0, 0.0, 77)
        assertEquals(77L, refilled.refillAtMs)
        assertEquals(0f, refilled.kmSinceRefill)
        assertEquals(0f, refilled.litresSinceRefill)
        assertEquals(7f, refilled.remainingL!!, 1e-6f)
    }

    @Test
    fun segmentsDrainTheTankAndNeverGoBelowZero() {
        var ledger = FuelLedger(remainingL = 0.25f, refillAtMs = 1)
        ledger = FuelTracking.recordSegment(ledger, 10.0, 0.2)
        assertEquals(0.05f, ledger.remainingL!!, 1e-6f)
        assertEquals(10f, ledger.kmSinceRefill, 1e-6f)
        ledger = FuelTracking.recordSegment(ledger, 10.0, 0.2)
        assertEquals(0f, ledger.remainingL!!, 0f)
        assertEquals(20f, ledger.kmSinceRefill, 1e-6f)
        assertEquals(0.4f, ledger.litresSinceRefill, 1e-6f)
    }

    @Test
    fun withoutABaselineOnlyTheLevelMoves() {
        val ledger = FuelTracking.recordSegment(FuelLedger(remainingL = 5f), 10.0, 0.2)
        assertEquals(4.8f, ledger.remainingL!!, 1e-6f)
        assertEquals(0f, ledger.kmSinceRefill)
        assertFalse(FuelTracking.hasRefillBaseline(ledger))
    }

    @Test
    fun correctingTheLevelCreatesABaselineOnlyOnce() {
        val first = FuelTracking.correctTankLevel(FuelLedger(), 2.0, 500)
        assertEquals(500L, first.refillAtMs)
        val second = FuelTracking.correctTankLevel(first.copy(kmSinceRefill = 12f), 3.0, 900)
        assertEquals(500L, second.refillAtMs)
        assertEquals(12f, second.kmSinceRefill)
        assertEquals(3f, second.remainingL!!, 0f)
    }

    @Test
    fun reminderFiresWhenRangeIsAtOrBelowTheThreshold() {
        // Fresh baseline: projected mileage falls back to the fast-mileage setting (55 km/L).
        val atThreshold = FuelLedger(remainingL = (30f / 55f), refillAtMs = 1)
        val range = FuelTracking.remainingRange(atThreshold, settings)
        assertEquals(range <= 30.0, FuelTracking.needsRefill(atThreshold, settings))
        assertTrue(FuelTracking.needsRefill(FuelLedger(remainingL = 0.1f, refillAtMs = 1), settings))
        assertFalse(FuelTracking.needsRefill(FuelLedger(remainingL = 8f, refillAtMs = 1), settings))
    }

    private fun ride(startDay: Long, endDay: Long, km: Double) = RideUsage(startDay * day + 3_600_000, endDay * day + 7_200_000, km)

    @Test
    fun dailyDistanceIsTheLatestRidingDayAtOrBeforeToday() {
        val today = LocalDate.ofEpochDay(100)
        val rides = listOf(ride(97, 97, 10.0), ride(98, 98, 7.0), ride(98, 98, 5.0), ride(101, 101, 99.0))
        assertEquals(12.0, FuelTracking.averageDailyKm(rides, today, zone), 1e-9)
        assertEquals(0.0, FuelTracking.averageDailyKm(emptyList(), today, zone), 0.0)
        assertEquals(0.0, FuelTracking.averageDailyKm(listOf(ride(98, 98, 0.0), ride(98, 98, Double.NaN)), today, zone), 0.0)
    }

    @Test
    fun aFullWeekNeedsTheEarliestRideSevenDaysAgo() {
        val rides = listOf(ride(94, 94, 3.0), ride(99, 99, 3.0))
        assertTrue(FuelTracking.hasFullWeek(rides, LocalDate.ofEpochDay(100), zone))
        assertFalse(FuelTracking.hasFullWeek(listOf(ride(95, 95, 3.0)), LocalDate.ofEpochDay(100), zone))
        assertFalse(FuelTracking.hasFullWeek(listOf(ride(80, 80, 0.0)), LocalDate.ofEpochDay(100), zone))
        assertFalse(FuelTracking.hasFullWeek(emptyList(), LocalDate.ofEpochDay(100), zone))
    }
}
