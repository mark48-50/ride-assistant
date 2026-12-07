package com.example.rideassistant;

public final class DialRangeTest {
    public static void main(String[] args) {
        DialRange range = new DialRange();
        if (range.update(51, 1000, false)
                || range.update(51, 2000, true)
                || range.update(50, 3000, true)
                || range.update(52, 4000, true)
                || range.update(52, 5000, true)
                || range.update(52, 6000, true)
                || range.update(52, 6999, true)
                || !range.update(52, 7000, true)
                || !range.update(0, 8000, true)) {
            throw new AssertionError("Incorrect dial range timing");
        }
        DialRange gap = new DialRange();
        gap.update(52, 1000, false);
        if (gap.update(52, 5000, false)) throw new AssertionError("GPS gap counted as movement");
        if (!range.update(39, 9000, true)
                || !range.update(40, 10000, true)
                || !range.update(39, 11000, true)
                || !range.update(39, 15999, true)
                || range.update(39, 16000, true)) {
            throw new AssertionError("Incorrect five-second return threshold");
        }
        System.out.println("Dial range threshold, timing, and GPS gaps passed.");
    }
}
