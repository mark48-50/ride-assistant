package com.example.rideassistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of the Java DialRange, SpeedPolicy, FuelEstimate, MotionTrail and RouteSegments tests. */
class SmallLogicTest {
    // ---- DialRange -------------------------------------------------------------------

    @Test
    fun dialRangeThresholdsTimingAndGaps() {
        val range = DialRange()
        assertEquals(60, range.update(51.0, 1000, false))
        assertEquals(60, range.update(51.0, 5000, false))
        assertEquals(60, range.update(52.0, 6500, true))
        assertEquals(90, range.update(52.0, 8000, true))
        assertEquals(90, range.update(75.0, 9000, true))
        assertEquals(120, range.update(76.0, 10000, true))
        var t = 11000L
        while (t < 16000) { assertEquals(120, range.update(64.0, t, true)); t += 1000 }
        assertEquals(90, range.update(64.0, 16000, true))
        t = 17000
        while (t < 22000) { assertEquals(90, range.update(39.0, t, true)); t += 1000 }
        assertEquals(60, range.update(39.0, 22000, true))
    }

    @Test
    fun dialRangeBoundariesAreExclusive() {
        // 50 does not widen, 75 does not jump, 40 does not narrow, 65 does not step down from 120.
        val a = DialRange()
        assertEquals(60, a.update(50.0, 0, true))
        assertEquals(60, a.update(50.0, 10000, true))
        val b = DialRange()
        b.update(60.0, 0, true); b.update(60.0, 3000, true); b.update(60.0, 3001, true)
        assertEquals(90, b.update(75.0, 9000, true))
        val c = DialRange()
        c.update(80.0, 0, true)
        assertEquals(120, c.update(65.0, 1000, true))
        assertEquals(120, c.update(65.0, 20000, true))
    }

    // ---- SpeedPolicy -----------------------------------------------------------------

    @Test
    fun speedPolicyBandsAndDeadlines() {
        val policy = SpeedPolicy()
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(20.0, 0))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(40.0, 1000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(50.0, 2000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(51.0, 3000))
        assertEquals(SpeedPolicy.Band.FAST, policy.pendingBand(3000))
        assertEquals(8000L, policy.switchAt(3000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(51.0, 7999))
        assertEquals(SpeedPolicy.Band.FAST, policy.update(51.0, 8000))
        assertNull(policy.pendingBand(8000))
        assertEquals(SpeedPolicy.Band.FAST, policy.update(45.0, 9000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(25.0, 10000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(0.0, 11000))
        assertEquals(SpeedPolicy.Band.STOPPED, policy.pendingBand(11000))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(0.0, 15999))
        assertEquals(SpeedPolicy.Band.STOPPED, policy.update(0.0, 16000))
        policy.update(10.0, 17000)
        assertFalse("Pause while moving", policy.canApply(SpeedPolicy.Band.STOPPED))
        assertEquals(SpeedPolicy.Band.SLOW, policy.update(25.0, 18000))
    }

    @Test
    fun speedPolicyEdgeSpeeds() {
        val policy = SpeedPolicy()
        // 2.0 is stopped, 2.001 is not. 19.999 is in no band, 20.0 and 40.0 are slow, 40.001 is not.
        assertNull(SpeedPolicy().update(2.001, 0))
        assertNull(SpeedPolicy().update(19.999, 0))
        assertEquals(SpeedPolicy.Band.SLOW, SpeedPolicy().update(20.0, 0))
        assertEquals(SpeedPolicy.Band.SLOW, SpeedPolicy().update(40.0, 0))
        assertNull(SpeedPolicy().update(40.001, 0))
        assertNull(SpeedPolicy().update(50.0, 0))
        assertNull(policy.update(2.001, 0))
        assertEquals(SpeedPolicy.Band.STOPPED.mode, 2)
        assertEquals(SpeedPolicy.Band.SLOW.mode, 1)
        assertEquals(SpeedPolicy.Band.FAST.mode, 8)
        assertEquals(listOf(0, 35, 80), SpeedPolicy.Band.entries.map { it.volume })
    }

    @Test
    fun speedPolicyDeadlinesAtFourNineNineNineAndFiveThousand() {
        val p = SpeedPolicy()
        p.update(0.0, 1000)
        assertNull(p.update(0.0, 5999))
        assertEquals(SpeedPolicy.Band.STOPPED, p.update(0.0, 6000))
        val q = SpeedPolicy()
        q.update(60.0, 0)
        assertNull(q.update(60.0, 4999))
        assertEquals(SpeedPolicy.Band.FAST, q.update(60.0, 5000))
    }

    @Test
    fun speedPolicyPendingIsCancelledByAnotherBandAndByReset() {
        val p = SpeedPolicy()
        p.update(0.0, 0)
        assertEquals(SpeedPolicy.Band.STOPPED, p.pendingBand(1000))
        p.update(30.0, 2000) // slow wins at once and clears the pending stop
        assertNull(p.pendingBand(2000))
        p.update(0.0, 3000)
        assertEquals(SpeedPolicy.Band.STOPPED, p.pendingBand(3500))
        p.resetCandidate()
        assertNull(p.pendingBand(3500))
        assertEquals(0L, p.switchAt(3500))
    }

    @Test
    fun speedPolicyCanApplyRules() {
        val p = SpeedPolicy()
        assertFalse(p.canApply(SpeedPolicy.Band.SLOW)) // nothing settled yet
        p.update(30.0, 0)
        assertTrue(p.canApply(SpeedPolicy.Band.SLOW))
        p.resetCandidate()
        assertTrue("A settled band with no candidate still applies", p.canApply(SpeedPolicy.Band.SLOW))
        val s = SpeedPolicy()
        s.update(0.0, 0); s.update(0.0, 5000)
        assertTrue(s.canApply(SpeedPolicy.Band.STOPPED))
        s.resetCandidate()
        assertFalse("A stop never applies without a fresh candidate", s.canApply(SpeedPolicy.Band.STOPPED))
    }

    // ---- FuelEstimate ----------------------------------------------------------------

    private fun near(reading: Double, expected: Double) =
        assertEquals(expected, reading, 0.000001)

    @Test
    fun fuelCurveAndSegments() {
        near(FuelEstimate.mileage(50.0), 62.5)
        near(FuelEstimate.mileage(50.0, 72.0, 58.0), 72.0)
        near(FuelEstimate.mileage(70.0), 55.0)
        assertTrue("Slow riding matched peak mileage.", FuelEstimate.mileage(30.0) < FuelEstimate.mileage(50.0))
        assertTrue(
            "Mileage did not fall as speed rose.",
            FuelEstimate.mileage(50.0) > FuelEstimate.mileage(65.0) &&
                FuelEstimate.mileage(65.0) > FuelEstimate.mileage(67.5) &&
                FuelEstimate.mileage(67.5) > FuelEstimate.mileage(70.0) &&
                FuelEstimate.mileage(70.0) > FuelEstimate.mileage(85.0) &&
                FuelEstimate.mileage(85.0) > FuelEstimate.mileage(100.0),
        )
        val economy = 62.5
        val fast = 55.0
        near(FuelEstimate.segmentLitres(50.0, 50.0, 2000, economy, fast), 50 * 2 / 3600.0 / economy)
        near(FuelEstimate.segmentLitres(0.0, 0.0, 2000, economy, fast), 0.0)
        val hardPull = FuelEstimate.segmentLitres(20.0, 50.0, 2000, economy, fast)
        val steadyRateDuringPull = FuelEstimate.segmentLitres(50.0, 20.0, 2000, economy, fast)
        assertTrue("Hard acceleration did not increase fuel use.", hardPull > 2 * steadyRateDuringPull)
        val slowPullExtra = FuelEstimate.segmentLitres(20.0, 50.0, 3000, economy, fast) -
            FuelEstimate.segmentLitres(50.0, 20.0, 3000, economy, fast)
        assertTrue("Effort did not depend on acceleration rate.", hardPull - steadyRateDuringPull > slowPullExtra)
        near(
            FuelEstimate.segmentLitres(40.0, 40.8, 500, economy, fast),
            FuelEstimate.segmentLitres(40.8, 40.0, 500, economy, fast),
        )
        near(
            FuelEstimate.segmentLitres(20.0, 100.0, 1000, economy, fast),
            FuelEstimate.segmentLitres(100.0, 20.0, 1000, economy, fast),
        )
        near(
            FuelEstimate.segmentLitres(20.0, 50.0, 4200, economy, fast),
            FuelEstimate.segmentLitres(50.0, 20.0, 4200, economy, fast),
        )
        near(FuelEstimate.segmentLitres(20.0, 50.0, 5400, economy, fast), 0.0)
    }

    @Test
    fun fuelRangeRefillAndDays() {
        near(FuelEstimate.litres(0.0, 0.0), 0.0)
        near(FuelEstimate.refillLitres(true, 500.0, 111.0), 500.0 / 111)
        near(FuelEstimate.refillLitres(false, 4.5, 111.0), 4.5)
        near(FuelEstimate.remainingRange(0.5), 27.5)
        near(FuelEstimate.remainingRange(2.0, 58.0), 116.0)
        near(FuelEstimate.tankMileage(12.0, 0.3, 55.0), 40.0)
        near(FuelEstimate.tankMileage(2.0, 0.05, 55.0), 5 / (0.05 + 3.0 / 55))
        near(FuelEstimate.tankMileage(0.0, 0.0, 55.0), 55.0)
        near(FuelEstimate.daysRemaining(2.0, FuelEstimate.mileage(50.0)), 3.125)
        near(FuelEstimate.daysRemaining(2.0, FuelEstimate.mileage(70.0)), 2.75)
        near(FuelEstimate.daysRemaining(2.0, 0.0), 2.75)
        near(FuelEstimate.daysRemaining(0.0, 0.0), 0.0)
        assertTrue("Unknown inputs produced a fuel-days estimate.", FuelEstimate.daysRemaining(-1.0, 62.5).isNaN())
        assertTrue(FuelEstimate.daysRemaining(2.0, 50.0, 0.0).isNaN())
        near(FuelEstimate.daysRemaining(2.0, 50.0, 25.0), 4.0)
        assertEquals(2.75, FuelEstimate.daysRemaining(2.0, Double.POSITIVE_INFINITY), 0.0)
        near(FuelEstimate.litres(62.5, 50.0), 1.0)
        near(FuelEstimate.litres(55.0, 70.0, 62.5, 55.0), 1.0)
        assertEquals(0.25f, FuelEstimate.tankFraction(2.0, 8.0), 0f)
        assertEquals(1f, FuelEstimate.tankFraction(10.0, 8.0), 0f)
        assertEquals(0f, FuelEstimate.tankFraction(-1.0, 8.0), 0f)
        assertEquals(0f, FuelEstimate.tankFraction(3.0, 0.0), 0f)
        assertTrue(
            "Incorrect reserve warning boundary",
            FuelEstimate.needsRefill(0.5, 27.5) && !FuelEstimate.needsRefill(1.0, 30.0) &&
                !FuelEstimate.needsRefill(-1.0, 30.0),
        )
    }

    @Test
    fun fuelDefaultsMatchTheDocumentedValues() {
        assertEquals(111f, FuelEstimate.DEFAULT_PRICE, 0f)
        assertEquals(30f, FuelEstimate.DEFAULT_REMINDER_KM, 0f)
        assertEquals(40, FuelEstimate.DAILY_DISTANCE_KM)
        assertEquals(62.5f, FuelEstimate.DEFAULT_ECONOMY, 0f)
        assertEquals(55f, FuelEstimate.DEFAULT_FAST, 0f)
        // Elapsed time outside (0, 5000] ms contributes nothing, 5000 itself counts.
        near(FuelEstimate.segmentLitres(30.0, 30.0, 0, 62.5, 55.0), 0.0)
        near(FuelEstimate.segmentLitres(30.0, 30.0, -5, 62.5, 55.0), 0.0)
        assertTrue(FuelEstimate.segmentLitres(30.0, 30.0, 5000, 62.5, 55.0) > 0)
        near(FuelEstimate.segmentLitres(30.0, 30.0, 5001, 62.5, 55.0), 0.0)
    }

    // ---- MotionTrail -----------------------------------------------------------------

    @Test
    fun motionTrailParityAndClearing() {
        val trail = MotionTrail()
        val start = 1_000_000_000L
        trail.sample(0f, start, 20f)
        val at120 = trail.sample(3f, start + 8_000_000L, 20f)
        trail.reset()
        trail.sample(0f, start, 20f)
        val at60 = trail.sample(6f, start + 16_000_000L, 20f)
        assertTrue("The blur exposure changed with the refresh rate.", Math.abs(at120 - at60) <= 0.001 && at60 > 0)
        assertTrue(
            "The blur did not clear, reverse, or cap correctly.",
            trail.sample(6f, start + 32_000_000L, 20f) == 0f &&
                trail.sample(-50f, start + 48_000_000L, 20f) == -20f &&
                trail.sample(5f, start + 150_000_000L, 20f) == 0f,
        )
    }

    @Test
    fun motionTrailIgnoresTooShortAndTooLongFrames() {
        val trail = MotionTrail()
        trail.sample(0f, 5_000_000L, 20f)
        assertEquals(0f, trail.sample(5f, 5_000_000L + 999_999L, 20f), 0f)
        trail.reset()
        trail.sample(0f, 5_000_000L, 20f)
        assertTrue(trail.sample(1f, 5_000_000L + 1_000_000L, 20f) > 0)
        trail.reset()
        trail.sample(0f, 5_000_000L, 20f)
        assertTrue(trail.sample(1f, 5_000_000L + 45_000_000L, 20f) > 0)
        trail.reset()
        trail.sample(0f, 5_000_000L, 20f)
        assertEquals(0f, trail.sample(1f, 5_000_000L + 45_000_001L, 20f), 0f)
    }

    // ---- RouteSegments ---------------------------------------------------------------

    private fun segments(times: LongArray, speeds: DoubleArray, average: Double): String {
        val lines = ArrayList<String>()
        RouteSegments.visit(times, speeds, average) { start, end, slow ->
            lines += "$start-$end" + if (slow) " slow" else " normal"
        }
        return lines.joinToString(", ")
    }

    @Test
    fun routeSegmentCases() {
        assertEquals("", segments(LongArray(0), DoubleArray(0), 30.0))
        assertEquals("", segments(longArrayOf(0), doubleArrayOf(20.0), 30.0))
        assertEquals(
            "0-2 slow, 2-3 normal, 3-4 slow",
            segments(longArrayOf(0, 1000, 2000, 3000, 4000), doubleArrayOf(10.0, 10.0, 40.0, 40.0, 10.0), 30.0),
        )
        assertEquals(
            "0-1 normal, 2-3 normal",
            segments(longArrayOf(0, 5000, 10001, 11001, 10000), doubleArrayOf(30.0, 30.0, 30.0, 30.0, 30.0), 30.0),
        )
        assertEquals("0-1 normal", segments(longArrayOf(0, 1000), doubleArrayOf(0.0, 2.0), 30.0))
    }

    @Test
    fun routeGapBoundaryIsFiveThousandMilliseconds() {
        assertTrue(RouteSegments.connected(longArrayOf(0, 5000), 1))
        assertFalse(RouteSegments.connected(longArrayOf(0, 5001), 1))
        assertFalse(RouteSegments.connected(longArrayOf(10, 9), 1))
        assertTrue(RouteSegments.slow(doubleArrayOf(2.0, 4.0), 1, 30.0))
        assertFalse(RouteSegments.slow(doubleArrayOf(2.0, 2.0), 1, 30.0))
        assertFalse(RouteSegments.slow(doubleArrayOf(30.0, 30.0), 1, 30.0))
    }

    // ---- GlassMotion and IconConfig --------------------------------------------------

    @Test
    fun glassMotionSettlesAndStartsAtZero() {
        assertEquals(0f, GlassMotion.settle(0f), 1e-6f)
        assertEquals(1f, GlassMotion.settle(1f), 0f)
        assertEquals(1f, GlassMotion.settle(5f), 0f)
        assertTrue(Math.abs(GlassMotion.settle(0.9f) - 1f) < 0.01f)
    }

    @Test
    fun iconCatalogueKeepsTheJavaOrderIdsAndTimings() {
        val expected = listOf(
            Triple("SPEEDOMETER", null, 200), Triple("FUEL", null, 200), Triple("CLOCK", "clock", 240),
            Triple("BACK", "arrow-left", 180), Triple("ROUTE_START", "target", 360),
            Triple("ROUTE_END", "circle", 0), Triple("GPS", "map", 480), Triple("PLAY_PAUSE", "play-pause", 230),
            Triple("PREVIOUS", "skip-back", 320), Triple("NEXT", "skip-forward", 320),
            Triple("EARBUDS", "headphones", 320), Triple("ADAPTIVE", "toggle", 240),
            Triple("RIDE_DATA", "bar-chart-2", 320), Triple("RIDE_DETAILS", "visibility-v3", 250),
        )
        assertEquals(expected, IconConfig.entries.map { Triple(it.name, it.assetId, it.durationMs) })
        assertEquals(listOf(IconConfig.GPS), IconConfig.entries.filter { it.canLoop })
    }
}
