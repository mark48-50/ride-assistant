package com.example.rideassistant;

/** Moves promptly toward a measured speed and comes to rest without overshooting. */
final class DialMotion {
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
        durationMs = delta == 0 ? 0 : Math.max(110, Math.min(330, fixIntervalMs * 34 / 100));
        double slope = momentum * durationMs;
        entrySlope = slope * delta > 0
                ? Math.copySign(Math.min(Math.abs(slope), 2 * Math.abs(delta)), delta) : 0.65 * delta;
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
