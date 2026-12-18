package com.example.rideassistant;

/**
 * The clock the rider sees. The Ride tab has always run it ten minutes ahead, so the Navigation tab
 * (current time and arrival) reads from the same place and can never disagree with it.
 */
final class RideClock {
    static final long AHEAD_MS = 10 * 60_000L;

    private RideClock() {}

    static long now() {
        return System.currentTimeMillis() + AHEAD_MS;
    }
}
