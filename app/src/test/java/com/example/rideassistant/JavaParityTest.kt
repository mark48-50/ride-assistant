package com.example.rideassistant

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Test
import com.example.rideassistant.domain.DialMotion as KDialMotion
import com.example.rideassistant.domain.DialRange as KDialRange
import com.example.rideassistant.domain.FuelEstimate as KFuelEstimate
import com.example.rideassistant.domain.GlassMotion as KGlassMotion
import com.example.rideassistant.domain.MotionTrail as KMotionTrail
import com.example.rideassistant.domain.RouteSegments as KRouteSegments
import com.example.rideassistant.domain.SpeedForecast as KSpeedForecast
import com.example.rideassistant.domain.SpeedPolicy as KSpeedPolicy

/**
 * Runs the Kotlin domain classes and the original Java classes side by side on thousands of
 * seeded random inputs and requires identical bits, not just close values. The Java classes
 * stay in the module until Phase 6, and this test is deleted with them.
 *
 * Plain names (DialMotion, FuelEstimate, ...) are the Java classes in this package. The Kotlin
 * ports carry a K prefix through import aliases.
 */
class JavaParityTest {
    private fun bits(f: Float) = java.lang.Float.floatToRawIntBits(f)
    private fun bits(d: Double) = java.lang.Double.doubleToRawLongBits(d)

    private fun same(label: String, expected: Float, actual: Float) =
        assertEquals("$label expected $expected got $actual", bits(expected), bits(actual))

    private fun same(label: String, expected: Double, actual: Double) =
        assertEquals("$label expected $expected got $actual", bits(expected), bits(actual))

    private fun speed(r: Random): Float = when (r.nextInt(8)) {
        0 -> 0f
        1 -> -0f
        2 -> (r.nextInt(13) * 10).toFloat()
        3 -> r.nextFloat() * 4
        else -> r.nextFloat() * 130
    }

    @Test
    fun dialMotionMatchesJavaBitForBit() {
        val r = Random(20261212)
        repeat(400) { scenario ->
            val java = DialMotion()
            val kotlin = KDialMotion()
            var now = r.nextInt(5000).toLong()
            var shown = speed(r)
            repeat(60) { step ->
                val op = r.nextInt(10)
                val label = "scenario $scenario step $step"
                when {
                    op == 0 -> { java.clear(); kotlin.clear() }
                    op < 4 -> {
                        val target = if (r.nextBoolean()) speed(r) else shown
                        java.retarget(target, now, shown)
                        kotlin.retarget(target, now, shown)
                    }
                    op < 6 -> {
                        val target = speed(r)
                        val interval = 200L + r.nextInt(2800)
                        java.retarget(target, now, shown, interval)
                        kotlin.retarget(target, now, shown, interval)
                    }
                    else -> {
                        val target = speed(r)
                        val interval = 200L + r.nextInt(2800)
                        val brake = if (r.nextBoolean()) r.nextFloat() else 0f
                        java.retarget(target, now, shown, interval, brake)
                        kotlin.retarget(target, now, shown, interval, brake)
                    }
                }
                repeat(5) {
                    now += r.nextInt(700)
                    same("$label speedAt($now)", java.speedAt(now), kotlin.speedAt(now))
                    assertEquals("$label hasPending($now)", java.hasPending(now), kotlin.hasPending(now))
                }
                shown = java.speedAt(now)
                now += r.nextInt(2500)
            }
        }
    }

    @Test
    fun speedForecastMatchesJava() {
        val r = Random(7)
        repeat(60_000) {
            val previous = speed(r)
            val measured = speed(r)
            val interval = (r.nextInt(3200) - 100).toLong()
            same("braking $previous $measured $interval",
                SpeedForecast.brakingStrength(previous, measured, interval),
                KSpeedForecast.brakingStrength(previous, measured, interval))
            same("target $previous $measured $interval",
                SpeedForecast.target(previous, measured, interval),
                KSpeedForecast.target(previous, measured, interval))
        }
    }

    @Test
    fun fuelEstimateMatchesJava() {
        val r = Random(99)
        repeat(60_000) {
            val kmh = (r.nextDouble() * 160) - 8
            val economy = 35 + r.nextDouble() * 60
            val fast = 30 + r.nextDouble() * 60
            same("mileage", FuelEstimate.mileage(kmh), KFuelEstimate.mileage(kmh))
            same("mileage3", FuelEstimate.mileage(kmh, economy, fast), KFuelEstimate.mileage(kmh, economy, fast))
            val to = (r.nextDouble() * 160) - 8
            val elapsed = (r.nextInt(7000) - 500).toLong()
            same("segment $kmh $to $elapsed",
                FuelEstimate.segmentLitres(kmh, to, elapsed, economy, fast),
                KFuelEstimate.segmentLitres(kmh, to, elapsed, economy, fast))
            same("litres", FuelEstimate.litres(to, kmh), KFuelEstimate.litres(to, kmh))
            same("litres4", FuelEstimate.litres(to, kmh, economy, fast), KFuelEstimate.litres(to, kmh, economy, fast))
            val litres = (r.nextDouble() * 14) - 1
            same("range", FuelEstimate.remainingRange(litres), KFuelEstimate.remainingRange(litres))
            same("range2", FuelEstimate.remainingRange(litres, fast), KFuelEstimate.remainingRange(litres, fast))
            val km = (r.nextDouble() * 12) - 1
            same("tankMileage", FuelEstimate.tankMileage(km, litres, economy), KFuelEstimate.tankMileage(km, litres, economy))
            val recent = if (r.nextInt(5) == 0) 0.0 else economy
            same("days", FuelEstimate.daysRemaining(litres, recent), KFuelEstimate.daysRemaining(litres, recent))
            val daily = (r.nextDouble() * 60) - 5
            same("days3", FuelEstimate.daysRemaining(litres, recent, daily), KFuelEstimate.daysRemaining(litres, recent, daily))
            val reminder = r.nextDouble() * 60
            assertEquals(FuelEstimate.needsRefill(litres, reminder), KFuelEstimate.needsRefill(litres, reminder))
            val capacity = (r.nextDouble() * 15) - 1
            same("fraction", FuelEstimate.tankFraction(litres, capacity), KFuelEstimate.tankFraction(litres, capacity))
            val byAmount = r.nextBoolean()
            val price = 90 + r.nextDouble() * 40
            same("refill", FuelEstimate.refillLitres(byAmount, km, price), KFuelEstimate.refillLitres(byAmount, km, price))
        }
        same("price default", FuelEstimate.DEFAULT_PRICE, KFuelEstimate.DEFAULT_PRICE)
        same("reminder default", FuelEstimate.DEFAULT_REMINDER_KM, KFuelEstimate.DEFAULT_REMINDER_KM)
        same("economy default", FuelEstimate.DEFAULT_ECONOMY, KFuelEstimate.DEFAULT_ECONOMY)
        same("fast default", FuelEstimate.DEFAULT_FAST, KFuelEstimate.DEFAULT_FAST)
        assertEquals(FuelEstimate.DAILY_DISTANCE_KM, KFuelEstimate.DAILY_DISTANCE_KM)
    }

    @Test
    fun glassMotionMatchesJava() {
        val r = Random(5)
        repeat(100_000) {
            val t = (r.nextFloat() * 3) - 0.75f
            same("settle $t", GlassMotion.settle(t), KGlassMotion.settle(t))
        }
        for (t in floatArrayOf(0f, 1f, 0.5f, 0.999999f, 1.000001f, -0f)) {
            same("settle $t", GlassMotion.settle(t), KGlassMotion.settle(t))
        }
    }

    @Test
    fun motionTrailMatchesJava() {
        val r = Random(11)
        repeat(300) {
            val java = MotionTrail()
            val kotlin = KMotionTrail()
            var time = r.nextInt(2_000_000).toLong()
            repeat(80) {
                if (r.nextInt(12) == 0) { java.reset(); kotlin.reset() }
                time += r.nextInt(60_000_000)
                val position = (r.nextFloat() * 300) - 150
                val limit = 1f + r.nextFloat() * 25
                same("trail", java.sample(position, time, limit), kotlin.sample(position, time, limit))
            }
        }
    }

    private val interesting = doubleArrayOf(
        0.0, 1.999, 2.0, 2.001, 19.999, 20.0, 40.0, 40.001, 50.0, 50.001, 64.999, 65.0, 74.999, 75.0, 75.001, 120.0,
    )

    private fun randomSpeed(r: Random): Double =
        if (r.nextInt(3) == 0) interesting[r.nextInt(interesting.size)] else r.nextDouble() * 110

    @Test
    fun speedPolicyMatchesJava() {
        val r = Random(31)
        repeat(500) { scenario ->
            val java = SpeedPolicy()
            val kotlin = KSpeedPolicy()
            var now = r.nextInt(10_000).toLong()
            repeat(120) { step ->
                val label = "scenario $scenario step $step"
                if (r.nextInt(15) == 0) { java.resetCandidate(); kotlin.resetCandidate() }
                val speed = randomSpeed(r)
                assertEquals(label, java.update(speed, now)?.name, kotlin.update(speed, now)?.name)
                assertEquals(label, java.pendingBand(now)?.name, kotlin.pendingBand(now)?.name)
                assertEquals(label, java.switchAt(now), kotlin.switchAt(now))
                for (band in SpeedPolicy.Band.values()) {
                    val ported = KSpeedPolicy.Band.valueOf(band.name)
                    assertEquals("$label ${band.name}", java.canApply(band), kotlin.canApply(ported))
                    assertEquals(band.mode, ported.mode)
                    assertEquals(band.volume, ported.volume)
                }
                now += listOf(0, 1, 500, 999, 1000, 4999, 5000, 5001, 7000)[r.nextInt(9)]
            }
        }
    }

    @Test
    fun dialRangeMatchesJava() {
        val r = Random(41)
        repeat(500) { scenario ->
            val java = DialRange()
            val kotlin = KDialRange()
            var now = r.nextInt(10_000).toLong()
            repeat(150) { step ->
                val speed = randomSpeed(r)
                val contiguous = r.nextInt(6) != 0
                assertEquals("scenario $scenario step $step", java.update(speed, now, contiguous),
                    kotlin.update(speed, now, contiguous))
                now += listOf(0, 500, 1000, 2000, 2001, 2999, 3000, 4999, 5000, 6000)[r.nextInt(10)]
            }
        }
        assertEquals(DialRange.LOW, KDialRange.LOW)
        assertEquals(DialRange.MID, KDialRange.MID)
        assertEquals(DialRange.HIGH, KDialRange.HIGH)
    }

    @Test
    fun routeSegmentsMatchJava() {
        val r = Random(55)
        repeat(3000) { case ->
            val n = r.nextInt(25)
            val times = LongArray(n)
            val speeds = DoubleArray(n)
            var t = r.nextInt(1000).toLong()
            for (i in 0 until n) {
                t += listOf(-500, 0, 1000, 2000, 4999, 5000, 5001, 9000)[r.nextInt(8)]
                times[i] = t
                speeds[i] = if (r.nextInt(5) == 0) 2.0 else r.nextDouble() * 80
            }
            val average = r.nextDouble() * 60
            val expected = ArrayList<String>()
            RouteSegments.visit(times, speeds, average) { a, b, slow -> expected += "$a-$b-$slow" }
            val actual = ArrayList<String>()
            KRouteSegments.visit(times, speeds, average) { a, b, slow -> actual += "$a-$b-$slow" }
            assertEquals("case $case", expected, actual)
            for (end in 1 until n) {
                assertEquals(RouteSegments.connected(times, end), KRouteSegments.connected(times, end))
                assertEquals(RouteSegments.slow(speeds, end, average), KRouteSegments.slow(speeds, end, average))
            }
        }
    }
}
