package com.example.rideassistant.domain

/** Damped settle curve for the glass switch. Port of the Java `GlassMotion`. */
object GlassMotion {
    fun settle(time: Float): Float {
        if (time >= 1) return 1f
        // The Java source multiplies in Float and only then widens to Double. Keep that.
        val angle: Double = (11 * time).toDouble()
        val decay: Double = Math.exp((-9 * time).toDouble())
        return (1 - decay * (Math.cos(angle) + 9.0 / 11 * Math.sin(angle))).toFloat()
    }
}
