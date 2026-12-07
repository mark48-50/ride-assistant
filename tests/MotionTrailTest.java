package com.example.rideassistant;

public final class MotionTrailTest {
    public static void main(String[] args) {
        MotionTrail trail = new MotionTrail();
        long start = 1_000_000_000L;
        trail.sample(0, start, 20);
        float at120 = trail.sample(3, start + 8_000_000L, 20);
        trail.reset();
        trail.sample(0, start, 20);
        float at60 = trail.sample(6, start + 16_000_000L, 20);
        if (Math.abs(at120 - at60) > 0.001 || at60 <= 0) {
            throw new AssertionError("The blur exposure changed with the refresh rate.");
        }
        if (trail.sample(6, start + 32_000_000L, 20) != 0
                || trail.sample(-50, start + 48_000_000L, 20) != -20
                || trail.sample(5, start + 150_000_000L, 20) != 0) {
            throw new AssertionError("The blur did not clear, reverse, or cap correctly.");
        }
        System.out.println("Motion trails passed 60/120 Hz parity, direction, and clearing.");
    }
}
