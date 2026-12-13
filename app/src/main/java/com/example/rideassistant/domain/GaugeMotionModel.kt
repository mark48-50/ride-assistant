package com.example.rideassistant.domain

/**
 * The gauge's motion state, with no drawing. Mirrors `SpeedGauge.setSpeed`, `enqueueFix`,
 * `trackFrame` and the startup sweep. The caller supplies every timestamp, so tests need no UI.
 *
 * Two [DialMotion] instances run side by side: one for the needle, which may lead with a
 * short forecast, and one for the digits, which always aim at the measured speed.
 */
class GaugeMotionModel {
    private val motion = DialMotion()
    private val digitMotion = DialMotion()
    private var lastFix = -1L
    private var fixIntervalMs = 1000L
    private var forecast = 0f
    private var brakingStrength = 0f
    private var forecastUntil = 0L
    private var sweepStart = -1L
    private var sweepMax = 0f

    /** The latest measured speed, never below zero. */
    var speed = 0f
        private set
    var displayed = 0f
        private set
    var displayedDigits = 0f
        private set

    /** True while frames must keep running. The UI stops requesting frames when this is false. */
    var tracking = false
        private set

    val sweeping: Boolean get() = sweepStart >= 0

    /**
     * Take a new measured speed. A negative [fixTimeMs] clears the model, as the Java gauge did
     * when the ride ends. [animationsEnabled] is false when the system has animations turned off.
     */
    fun setSpeed(value: Float, fixTimeMs: Long, nowMs: Long, animationsEnabled: Boolean = true) {
        if (fixTimeMs < 0) {
            val hadReading = lastFix >= 0 || displayed != 0f
            lastFix = -1
            fixIntervalMs = 1000
            speed = 0f
            brakingStrength = 0f
            forecastUntil = 0
            motion.clear()
            digitMotion.clear()
            tracking = false
            if (hadReading && !sweeping) render(0f)
            return
        }
        if (fixTimeMs <= lastFix) return
        val interval = if (lastFix < 0) 0L else fixTimeMs - lastFix
        if (interval > 0 && interval <= 2000) {
            fixIntervalMs = (fixIntervalMs * 2 + interval) / 3
        }
        lastFix = fixTimeMs
        val next = Math.max(0f, value)
        brakingStrength = SpeedForecast.brakingStrength(speed, next, interval)
        forecast = SpeedForecast.target(speed, next, interval)
        forecastUntil =
            if (forecast == next) 0L else fixTimeMs + Math.min(1600L, Math.max(700L, fixIntervalMs + 200))
        speed = next
        if (sweeping) {
            if (speed <= 2) return
            sweepStart = -1
        }
        enqueueFix(nowMs, animationsEnabled)
    }

    /** Start the startup sweep from zero up to [max] and back. */
    fun sweep(max: Float, nowMs: Long, animationsEnabled: Boolean = true) {
        tracking = false
        motion.clear()
        digitMotion.clear()
        forecastUntil = 0
        sweepStart = -1
        render(0f)
        if (!animationsEnabled) {
            enqueueFix(nowMs, false)
            return
        }
        sweepMax = max
        sweepStart = nowMs
    }

    /** Advance one display frame. */
    fun frame(nowMs: Long, animationsEnabled: Boolean = true) {
        if (sweeping) {
            val fraction = Math.min(1f, Math.max(0f, (nowMs - sweepStart) / SWEEP_MS.toFloat()))
            render(sweepValue(fraction, sweepMax))
            if (fraction >= 1f) {
                sweepStart = -1
                enqueueFix(nowMs, animationsEnabled)
            }
            return
        }
        if (!tracking) return
        if (forecastUntil != 0L && nowMs >= forecastUntil) {
            forecastUntil = 0
            motion.retarget(speed, nowMs, displayed, fixIntervalMs)
        }
        displayed = motion.speedAt(nowMs)
        displayedDigits = digitMotion.speedAt(nowMs)
        if (!motion.hasPending(nowMs) && !digitMotion.hasPending(nowMs) && forecastUntil == 0L) {
            tracking = false
        }
    }

    private fun enqueueFix(nowMs: Long, animationsEnabled: Boolean) {
        if (lastFix < 0) return
        if (!animationsEnabled) {
            tracking = false
            render(speed)
            return
        }
        motion.retarget(
            if (nowMs < forecastUntil) forecast else speed,
            nowMs, displayed, fixIntervalMs, brakingStrength,
        )
        digitMotion.retarget(speed, nowMs, displayedDigits, fixIntervalMs, brakingStrength)
        if (tracking) return
        if (!motion.hasPending(nowMs) && !digitMotion.hasPending(nowMs) && nowMs >= forecastUntil) return
        tracking = true
    }

    private fun render(value: Float) {
        displayed = value
        displayedDigits = value
    }

    companion object {
        const val SWEEP_MS = 1700L

        /**
         * Startup sweep keyframes, linear between them: 0 at the start, [max] from 47% to 53%,
         * back to 0 at the end. This is Android's float keyframe interpolation.
         */
        fun sweepValue(fraction: Float, max: Float): Float = when {
            fraction <= 0f -> 0f
            fraction < 0.47f -> 0f + (fraction - 0f) / (0.47f - 0f) * (max - 0f)
            fraction < 0.53f -> max
            fraction < 1f -> max + (fraction - 0.53f) / (1f - 0.53f) * (0f - max)
            else -> 0f
        }
    }
}
