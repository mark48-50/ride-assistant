package com.example.rideassistant.domain

/**
 * Picks the 60, 90 or 120 km/h dial. Port of the Java `DialRange`.
 *
 * Above 75 km/h the dial jumps to 120 at once. Other changes need a qualifying speed held
 * for 3 s (widening from 60) or 5 s (anything else), and a gap in the fixes restarts the timer.
 * The storage key `dial_max` is a data-layer concern and lives there, not here.
 */
class DialRange {
    private var range = LOW
    private var candidate = LOW
    private var qualifyingSince = 0L

    fun update(speed: Double, time: Long, contiguous: Boolean): Int {
        if (speed > 75) {
            range = HIGH
            candidate = HIGH
            return range
        }
        var next = range
        if (range == LOW && speed > 50) next = MID
        else if (range != LOW && speed < 40) next = LOW
        else if (range == HIGH && speed < 65) next = MID

        if (!contiguous || next != candidate) qualifyingSince = time
        candidate = next
        if (candidate != range && time - qualifyingSince >= (if (range == LOW) 3000L else 5000L)) {
            range = candidate
        }
        return range
    }

    companion object {
        const val LOW = 60
        const val MID = 90
        const val HIGH = 120
    }
}
