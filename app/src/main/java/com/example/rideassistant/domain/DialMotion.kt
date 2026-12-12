package com.example.rideassistant.domain

/**
 * Retargets each GPS fix from the current needle position without overshooting.
 *
 * Port of the Java `DialMotion`. It is a hand-tuned cubic Hermite curve, not a generic
 * spring, and every Float/Double promotion below matches the Java source on purpose.
 */
class DialMotion {
    private var startedAt = 0L
    private var durationMs = 0L
    private var from = 0f
    private var target = Float.NaN
    private var entrySlope = 0.0

    fun clear() {
        target = Float.NaN
        durationMs = 0
    }

    fun retarget(
        speed: Float,
        now: Long,
        displayed: Float,
        fixIntervalMs: Long = 1000,
        brakingStrength: Float = 0f,
    ) {
        // Float.compare treats NaN as equal to NaN and -0.0 as below 0.0, like Java.
        if (java.lang.Float.compare(speed, target) == 0) return
        val momentum = velocityAt(now)
        from = displayed
        target = speed
        startedAt = now
        val delta: Float = target - from
        // Keep motion alive across the next fix. Traffic gets a quicker initial
        // response; cruising gets a longer, calmer sweep. Blend the two ranges.
        val cruise: Double = Math.max(0.0, Math.min(1.0, (speed - 40) / 15.0))
        val trafficDuration: Long = Math.max(1500L, Math.min(2100L, fixIntervalMs * 170 / 100))
        durationMs = if (delta == 0f) 0L else trafficDuration + Math.round(450 * cruise)
        val brake: Double = if (delta < 0) brakingStrength.toDouble() else 0.0
        val brakeDuration: Long = Math.max(850L, Math.min(1850L, fixIntervalMs + 100))
        durationMs -= Math.round((durationMs - brakeDuration) * brake)
        val slope: Double = momentum * durationMs
        val defaultSlope: Double = 2.2 - 1.1 * cruise
        // Start steeper for a real speed drop, then ease into the new reading.
        val carry: Double =
            if (slope * delta > 0) Math.min(Math.abs(slope / delta), 2.5) else defaultSlope
        entrySlope = (carry + (2.7 - carry) * brake) * delta
    }

    fun hasPending(now: Long): Boolean = durationMs > 0 && now - startedAt < durationMs

    fun speedAt(now: Long): Float {
        if (target.isNaN()) return 0f
        if (!hasPending(now)) return target
        val t: Double = Math.max(0.0, (now - startedAt) / durationMs.toDouble())
        val delta: Double = (target - from).toDouble()
        return (from + t * (entrySlope + t * (3 * delta - 2 * entrySlope + t * (entrySlope - 2 * delta))))
            .toFloat()
    }

    private fun velocityAt(now: Long): Double {
        if (!hasPending(now)) return 0.0
        val t: Double = Math.max(0.0, (now - startedAt) / durationMs.toDouble())
        val delta: Double = (target - from).toDouble()
        return (entrySlope + t * (6 * delta - 4 * entrySlope + t * (3 * entrySlope - 6 * delta))) /
            durationMs
    }
}
