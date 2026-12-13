package com.example.rideassistant.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of `tests/DialMotionTest.java`, every case kept, plus the NaN and clear behaviour. */
class DialMotionTest {
    @Test
    fun needleRespondsImmediatelyWithoutOvershootAndSettles() {
        val motion = DialMotion()
        motion.retarget(35f, 1000, 10f)
        assertTrue("The needle waited before responding.", motion.speedAt(1016) > 10)
        assertTrue(
            "The needle should keep moving between GPS fixes.",
            motion.speedAt(1330) > 18 && motion.speedAt(1330) < 35,
        )
        var previous = 10f
        var now = 1010L
        while (now <= 2800) {
            val value = motion.speedAt(now)
            assertTrue("Needle reversed or overshot.", value >= previous && value <= 35)
            previous = value
            now += 10
        }
        assertTrue("Needle did not settle.", previous == 35f && !motion.hasPending(2800))
        motion.retarget(35f, 2800, previous)
        assertTrue(
            "Repeated speed restarted the needle.",
            motion.speedAt(2800) == 35f && motion.speedAt(5000) == 35f && !motion.hasPending(5000),
        )
    }

    @Test
    fun trafficRespondsFasterThanCruising() {
        val traffic = DialMotion()
        val cruise = DialMotion()
        traffic.retarget(30f, 1000, 20f, 1000)
        cruise.retarget(65f, 1000, 55f, 1000)
        assertTrue(
            "Traffic should respond faster than cruising.",
            traffic.speedAt(1100) - 20 > cruise.speedAt(1100) - 55,
        )
        assertTrue(
            "Needle stopped before the next GPS fix.",
            traffic.hasPending(2100) && cruise.hasPending(2100),
        )
    }

    @Test
    fun retargetKeepsMomentumAndBrakingSettlesAtZero() {
        val motion = DialMotion()
        motion.retarget(35f, 1000, 10f)
        var settled = 10f
        var now = 1010L
        while (now <= 2800) { settled = motion.speedAt(now); now += 10 }
        motion.retarget(55f, 5000, 35f)
        val accelerating = motion.speedAt(5200)
        motion.retarget(62f, 5200, accelerating)
        assertTrue(
            "A new reading snapped the needle.",
            motion.speedAt(5200) == accelerating && motion.speedAt(5216) > accelerating,
        )
        val slowing = motion.speedAt(5400)
        motion.retarget(0f, 5400, slowing)
        assertTrue(
            "Braking did not settle at zero.",
            motion.speedAt(5416) < slowing && motion.speedAt(7600) == 0f && motion.speedAt(9999) == 0f,
        )
        assertEquals(35f, settled, 0f)
    }

    @Test
    fun forecastTargetCases() {
        assertTrue("Acceleration lead was not capped.", SpeedForecast.target(15f, 27f, 1000) == 30f)
        assertTrue("Braking lead did not respond at cruising speed.", SpeedForecast.target(68f, 59f, 1000) < 59)
        assertTrue("Prediction continued at cruising speed.", SpeedForecast.target(42f, 55f, 1000) == 55f)
        assertTrue(
            "Prediction interfered with the measured stop.",
            SpeedForecast.target(12f, 3f, 1000) == 3f && SpeedForecast.target(20f, 0f, 1000) == 0f,
        )
        assertTrue("A GPS gap was used to predict speed.", SpeedForecast.target(15f, 27f, 2500) == 27f)
    }

    @Test
    fun brakingStrengthCases() {
        assertTrue(
            "Cruising variation incorrectly triggered quick braking.",
            SpeedForecast.brakingStrength(58f, 56f, 1000) == 0f,
        )
        assertTrue(
            "A GPS gap incorrectly triggered quick braking.",
            SpeedForecast.brakingStrength(54.7f, 22.4f, 3000) == 0f,
        )
        val oldBraking = DialMotion()
        val braking = DialMotion()
        val strength = SpeedForecast.brakingStrength(54.7f, 22.4f, 2001)
        oldBraking.retarget(22.4f, 1000, 54.7f, 2000)
        braking.retarget(22.4f, 1000, 54.7f, 2000, strength)
        assertTrue(
            "Ride 8 braking did not get faster smoothly.",
            braking.speedAt(1000) == 54.7f && braking.speedAt(1500) < oldBraking.speedAt(1500),
        )
        var previous = 54.7f
        var now = 1016L
        while (now <= 3000) {
            val value = braking.speedAt(now)
            assertTrue("Quick braking reversed or overshot.", value <= previous && value >= 22.4f)
            previous = value
            now += 16
        }
    }

    @Test
    fun noTargetReadsZeroAndClearForgetsTheTarget() {
        val motion = DialMotion()
        assertEquals(0f, motion.speedAt(123), 0f)
        assertFalse(motion.hasPending(123))
        motion.retarget(40f, 0, 0f)
        assertTrue(motion.hasPending(10))
        motion.clear()
        assertEquals(0f, motion.speedAt(10), 0f)
        assertFalse(motion.hasPending(10))
        // After clear the same speed is a new target again, not a repeat.
        motion.retarget(40f, 100, 5f)
        assertTrue(motion.hasPending(110))
    }
}
