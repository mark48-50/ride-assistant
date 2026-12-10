package com.example.rideassistant;

/** Retargets each GPS fix from the current needle position without overshooting. */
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
        retarget(speed, now, displayed, fixIntervalMs, 0);
    }

    void retarget(float speed, long now, float displayed, long fixIntervalMs, float brakingStrength) {
        if (Float.compare(speed, target) == 0) return;
        double momentum = velocityAt(now);
        from = displayed;
        target = speed;
        startedAt = now;
        float delta = target - from;
        // Keep motion alive across the next fix. Traffic gets a quicker initial
        // response; cruising gets a longer, calmer sweep. Blend the two ranges.
        double cruise = Math.max(0, Math.min(1, (speed - 40) / 15.0));
        long trafficDuration = Math.max(1500, Math.min(2100, fixIntervalMs * 170 / 100));
        durationMs = delta == 0 ? 0 : trafficDuration + Math.round(450 * cruise);
        double brake = delta < 0 ? brakingStrength : 0;
        long brakeDuration = Math.max(850, Math.min(1850, fixIntervalMs + 100));
        durationMs -= Math.round((durationMs - brakeDuration) * brake);
        double slope = momentum * durationMs;
        double defaultSlope = 2.2 - 1.1 * cruise;
        // Start steeper for a real speed drop, then ease into the new reading.
        double carry = slope * delta > 0 ? Math.min(Math.abs(slope / delta), 2.5) : defaultSlope;
        entrySlope = (carry + (2.7 - carry) * brake) * delta;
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
