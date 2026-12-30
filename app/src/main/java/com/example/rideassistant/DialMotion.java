package com.example.rideassistant;

/** Retargets each GPS fix from the current needle position without overshooting. */
final class DialMotion {
    static final long MIN_MS = 120, MAX_MS = 350;
    private long startedAt;
    private long durationMs;
    private float from;
    private float target = Float.NaN;
    private double entrySlope;

    void clear() {
        target = Float.NaN;
        durationMs = 0;
    }

    void retarget(float speed, long now, float displayed) {
        retarget(speed, now, displayed, 1000);
    }

    void retarget(float speed, long now, float displayed, long fixIntervalMs) {
        if (Float.compare(speed, target) == 0) return;
        double momentum = velocityAt(now);
        from = displayed;
        target = speed;
        startedAt = now;
        float delta = target - from;
        // The reading is already up to one fix old, so the sweep only has to hide the step.
        durationMs = delta == 0 ? 0 : duration(fixIntervalMs);
        // A monotonic cubic needs an entry slope between 0 and 3 times the change.
        double slope = momentum * durationMs;
        entrySlope = (slope * delta > 0 ? Math.min(Math.abs(slope / delta), 2.5) : 2.0) * delta;
    }

    static long duration(long fixIntervalMs) {
        return Math.max(MIN_MS, Math.min(MAX_MS, fixIntervalMs * 35 / 100));
    }

    boolean hasPending(long now) {
        return durationMs > 0 && now - startedAt < durationMs;
    }

    float speedAt(long now) {
        if (Float.isNaN(target)) return 0;
        if (!hasPending(now)) return target;
        double t = Math.max(0, (now - startedAt) / (double) durationMs);
        double delta = target - from;
        return (float) (from + t * (entrySlope
                + t * (3 * delta - 2 * entrySlope + t * (entrySlope - 2 * delta))));
    }

    private double velocityAt(long now) {
        if (!hasPending(now)) return 0;
        double t = Math.max(0, (now - startedAt) / (double) durationMs);
        double delta = target - from;
        return (entrySlope + t * (6 * delta - 4 * entrySlope
                + t * (3 * entrySlope - 6 * delta))) / durationMs;
    }
}
