package com.example.rideassistant;

final class SpeedForecast {
    private SpeedForecast() {}

    /** Weight the faster response by the measured drop, so cruising jitter stays smooth. */
    static float brakingStrength(float previous, float measured, long intervalMs) {
        float drop = previous - measured;
        if (intervalMs < 250 || intervalMs > 2100 || drop < 3) return 0;
        float dropPerSecond = drop * 1000 / intervalMs;
        return Math.max(0, Math.min(1, (dropPerSecond - 3) / 9));
    }

    /** A small visual lead, estimated from two recent GPS speed samples. */
    static float target(float previous, float measured, long intervalMs) {
        if (intervalMs < 250 || intervalMs > 1600 || measured < 8) return measured;
        float change = measured - previous;
        float rate = change * 1000 / intervalMs;
        if (Math.abs(change) < 2 || Math.abs(rate) < 3 || Math.abs(rate) > 40) return measured;
        // Fade acceleration prediction as the rider approaches cruising speed.
        // Keep braking response at higher speeds, but never predict a stop.
        float weight = rate > 0 ? Math.max(0, Math.min(1, (55 - measured) / 10)) : 1;
        float lead = Math.max(-3, Math.min(3, rate * 0.35f)) * weight;
        return measured + lead;
    }
}
