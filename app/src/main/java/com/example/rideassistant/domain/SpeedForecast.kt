package com.example.rideassistant.domain

/** Short visual lead and braking weight for the needle. Port of the Java `SpeedForecast`. */
object SpeedForecast {
    /** Weight the faster response by the measured drop, so cruising jitter stays smooth. */
    fun brakingStrength(previous: Float, measured: Float, intervalMs: Long): Float {
        val drop = previous - measured
        if (intervalMs < 250 || intervalMs > 2100 || drop < 3) return 0f
        val dropPerSecond: Float = drop * 1000 / intervalMs
        return Math.max(0f, Math.min(1f, (dropPerSecond - 3) / 9))
    }

    /** A small visual lead, estimated from two recent GPS speed samples. */
    fun target(previous: Float, measured: Float, intervalMs: Long): Float {
        if (intervalMs < 250 || intervalMs > 1600 || measured < 8) return measured
        val change = measured - previous
        val rate: Float = change * 1000 / intervalMs
        if (Math.abs(change) < 2 || Math.abs(rate) < 3 || Math.abs(rate) > 40) return measured
        // Fade acceleration prediction as the rider approaches cruising speed.
        // Keep braking response at higher speeds, but never predict a stop.
        val weight: Float = if (rate > 0) Math.max(0f, Math.min(1f, (55 - measured) / 10)) else 1f
        val lead: Float = Math.max(-3f, Math.min(3f, rate * 0.35f)) * weight
        return measured + lead
    }
}
