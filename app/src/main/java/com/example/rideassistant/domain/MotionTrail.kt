package com.example.rideassistant.domain

/** Motion-blur length from frame to frame. Port of the Java `MotionTrail`. */
class MotionTrail {
    private var previousTime = 0L
    private var previousPosition = 0f

    fun sample(position: Float, time: Long, limit: Float): Float {
        val elapsed = time - previousTime
        val delta = position - previousPosition
        previousTime = time
        previousPosition = position
        if (elapsed < 1_000_000L || elapsed > 45_000_000L) return 0f
        // A fixed 26ms exposure gives a similar trail at 60 and 120 Hz.
        return Math.max(-limit, Math.min(limit, delta * 26_000_000f / elapsed))
    }

    fun reset() {
        previousTime = 0
    }
}
