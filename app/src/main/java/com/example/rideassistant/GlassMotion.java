package com.example.rideassistant;

final class GlassMotion {
    private GlassMotion() {}

    static float settle(float time) {
        if (time >= 1) return 1;
        double angle = 11 * time;
        return (float) (1 - Math.exp(-9 * time) * (Math.cos(angle) + 9.0 / 11 * Math.sin(angle)));
    }
}
