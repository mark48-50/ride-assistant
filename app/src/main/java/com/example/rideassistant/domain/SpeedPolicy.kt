package com.example.rideassistant.domain

/**
 * Chooses the earbud mode and volume band for a speed. Port of the Java `SpeedPolicy`.
 *
 * Slow riding (20 to 40 km/h) applies at once. Stopped and fast riding must hold for
 * [SWITCH_DELAY_MS]. Speeds between the bands keep the band that was last settled.
 */
class SpeedPolicy {
    enum class Band(val mode: Int, val volume: Int) {
        STOPPED(2, 0),
        SLOW(1, 35),
        FAST(8, 80),
    }

    private var settled: Band? = null
    private var candidate: Band? = null
    private var since = 0L

    fun update(kmh: Double, now: Long): Band? {
        val next: Band? = when {
            kmh <= 2 -> Band.STOPPED
            kmh >= 20 && kmh <= 40 -> Band.SLOW
            kmh > 50 -> Band.FAST
            else -> null
        }
        if (next != candidate) {
            candidate = next
            since = now
        }
        val current = candidate
        if (current != null && now - since >= (if (current == Band.SLOW) 0L else SWITCH_DELAY_MS)) {
            settled = current
        }
        return settled
    }

    fun pendingBand(now: Long): Band? = if (switchAt(now) > now) candidate else null

    fun switchAt(now: Long): Long {
        val current = candidate
        if (current == null || current == settled || current == Band.SLOW) return 0
        val deadline = since + SWITCH_DELAY_MS
        return if (deadline > now) deadline else 0
    }

    fun canApply(band: Band): Boolean {
        val current = candidate
        return settled == band && (if (current == null) band != Band.STOPPED else current == band)
    }

    fun resetCandidate() {
        candidate = null
    }

    private companion object {
        const val SWITCH_DELAY_MS = 5000L
    }
}
