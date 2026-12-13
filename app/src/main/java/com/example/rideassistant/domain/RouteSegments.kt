package com.example.rideassistant.domain

/** Splits a saved route into runs above or below the average pace. Port of `RouteSegments`. */
object RouteSegments {
    fun interface Visitor {
        fun draw(firstPoint: Int, lastPoint: Int, belowAverage: Boolean)
    }

    fun connected(times: LongArray, end: Int): Boolean {
        val gap = times[end] - times[end - 1]
        return gap >= 0 && gap <= 5000
    }

    fun slow(speeds: DoubleArray, end: Int, average: Double): Boolean {
        val pace = (speeds[end - 1] + speeds[end]) / 2
        return pace > 2 && pace < average
    }

    // Adjacent runs of different colors share the point where the color changes.
    fun visit(times: LongArray, speeds: DoubleArray, average: Double, visitor: Visitor) {
        var end = 1
        while (end < times.size) {
            if (!connected(times, end)) {
                end++
                continue
            }
            val start = end - 1
            val below = slow(speeds, end, average)
            end++
            while (end < times.size && connected(times, end) && slow(speeds, end, average) == below) end++
            visitor.draw(start, end - 1, below)
        }
    }
}
