package com.example.rideassistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GaugeMotionModelTest {
    private fun GaugeMotionModel.runFrames(from: Long, to: Long, step: Long = 16) {
        var t = from
        while (t <= to) { frame(t); t += step }
    }

    @Test
    fun aFirstFixStartsTrackingAndTheNeedleArrivesAtTheMeasuredSpeed() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(40f, 1000, 1000)
        assertTrue(gauge.tracking)
        gauge.runFrames(1000, 4000)
        assertEquals(40f, gauge.displayed, 0f)
        assertEquals(40f, gauge.displayedDigits, 0f)
        assertFalse("stops requesting frames once settled", gauge.tracking)
        assertEquals(40f, gauge.speed, 0f)
    }

    @Test
    fun anOlderOrEqualFixTimeIsIgnored() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(30f, 2000, 2000)
        gauge.setSpeed(99f, 2000, 2010)
        gauge.setSpeed(99f, 1500, 2020)
        assertEquals(30f, gauge.speed, 0f)
    }

    @Test
    fun negativeSpeedIsClampedToZero() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(-5f, 1000, 1000)
        assertEquals(0f, gauge.speed, 0f)
    }

    @Test
    fun resetClearsTheReadingAndShowsZero() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(50f, 1000, 1000)
        gauge.runFrames(1000, 4000)
        gauge.setSpeed(0f, -1, 4100)
        assertEquals(0f, gauge.displayed, 0f)
        assertEquals(0f, gauge.displayedDigits, 0f)
        assertEquals(0f, gauge.speed, 0f)
        assertFalse(gauge.tracking)
        // A fix at an earlier time than before is now accepted again.
        gauge.setSpeed(20f, 500, 4200)
        assertEquals(20f, gauge.speed, 0f)
    }

    @Test
    fun resetWithNothingShownChangesNothing() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(0f, -1, 0)
        assertEquals(0f, gauge.displayed, 0f)
    }

    @Test
    fun reducedMotionJumpsStraightToTheReading() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(63f, 1000, 1000, animationsEnabled = false)
        assertEquals(63f, gauge.displayed, 0f)
        assertEquals(63f, gauge.displayedDigits, 0f)
        assertFalse(gauge.tracking)
    }

    @Test
    fun aForecastLeadEndsAndTheNeedleSettlesOnTheMeasuredSpeed() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(15f, 1000, 1000)
        gauge.runFrames(1000, 2000)
        gauge.setSpeed(27f, 2000, 2000) // a lead of up to 3 km/h is predicted
        gauge.runFrames(2000, 6000)
        assertEquals(27f, gauge.displayed, 0f)
        assertFalse(gauge.tracking)
    }

    @Test
    fun startupSweepGoesUpToTheMaximumAndBackToZero() {
        val gauge = GaugeMotionModel()
        gauge.sweep(120f, 0)
        assertTrue(gauge.sweeping)
        gauge.frame(1700L * 47 / 100)
        assertEquals(120f, gauge.displayed, 0.5f)
        gauge.frame(850)
        assertEquals(120f, gauge.displayed, 0f)
        gauge.frame(1700)
        assertEquals(0f, gauge.displayed, 0f)
        assertFalse(gauge.sweeping)
    }

    @Test
    fun sweepKeyframesAreLinearBetweenTheFourPoints() {
        assertEquals(0f, GaugeMotionModel.sweepValue(0f, 100f), 0f)
        assertEquals(50f, GaugeMotionModel.sweepValue(0.235f, 100f), 0.01f)
        assertEquals(100f, GaugeMotionModel.sweepValue(0.47f, 100f), 0f)
        assertEquals(100f, GaugeMotionModel.sweepValue(0.5f, 100f), 0f)
        assertEquals(100f, GaugeMotionModel.sweepValue(0.53f, 100f), 0.001f)
        assertEquals(50f, GaugeMotionModel.sweepValue(0.765f, 100f), 0.01f)
        assertEquals(0f, GaugeMotionModel.sweepValue(1f, 100f), 0f)
        assertEquals(0f, GaugeMotionModel.sweepValue(-1f, 100f), 0f)
        assertEquals(0f, GaugeMotionModel.sweepValue(2f, 100f), 0f)
    }

    @Test
    fun aSlowFixDuringTheSweepDoesNotCancelItButAMovingFixDoes() {
        val gauge = GaugeMotionModel()
        gauge.sweep(120f, 0)
        gauge.setSpeed(1f, 100, 100)
        assertTrue("a stationary reading leaves the sweep running", gauge.sweeping)
        gauge.setSpeed(30f, 200, 200)
        assertFalse("real movement cancels the sweep", gauge.sweeping)
        assertTrue(gauge.tracking)
    }

    @Test
    fun theSweepHandsOverToTheLastReadingWhenItEnds() {
        val gauge = GaugeMotionModel()
        gauge.sweep(120f, 0)
        gauge.setSpeed(1.5f, 100, 100)
        gauge.frame(1700)
        assertFalse(gauge.sweeping)
        assertTrue("the held reading now drives the needle", gauge.tracking || gauge.displayed == 1.5f)
        gauge.runFrames(1716, 5000)
        assertEquals(1.5f, gauge.displayed, 0f)
    }

    @Test
    fun sweepWithoutAnimationsShowsTheReadingAtOnce() {
        val gauge = GaugeMotionModel()
        gauge.setSpeed(44f, 1000, 1000)
        gauge.sweep(120f, 2000, animationsEnabled = false)
        assertFalse(gauge.sweeping)
        assertEquals(44f, gauge.displayed, 0f)
    }
}
