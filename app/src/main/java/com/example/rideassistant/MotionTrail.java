package com.example.rideassistant;

final class MotionTrail {
    private long previousTime;
    private float previousPosition;

    float sample(float position, long time, float limit) {
        long elapsed = time - previousTime;
        float delta = position - previousPosition;
        previousTime = time;
        previousPosition = position;
        if (elapsed < 1_000_000L || elapsed > 45_000_000L) return 0;
        // A fixed 26ms exposure gives a similar trail at 60 and 120 Hz.
        return Math.max(-limit, Math.min(limit, delta * 26_000_000f / elapsed));
    }

    void reset() {
        previousTime = 0;
    }
}
