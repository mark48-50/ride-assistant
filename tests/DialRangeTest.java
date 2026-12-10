package com.example.rideassistant;

public final class DialRangeTest {
    public static void main(String[] args) {
        DialRange range = new DialRange();
        expect(60, range.update(51, 1000, false));
        expect(60, range.update(51, 5000, false));
        expect(60, range.update(52, 6500, true));
        expect(90, range.update(52, 8000, true));
        expect(90, range.update(75, 9000, true));
        expect(120, range.update(76, 10000, true));
        for (int t = 11000; t < 16000; t += 1000) expect(120, range.update(64, t, true));
        expect(90, range.update(64, 16000, true));
        for (int t = 17000; t < 22000; t += 1000) expect(90, range.update(39, t, true));
        expect(60, range.update(39, 22000, true));
        System.out.println("Dial range threshold, timing, and GPS gaps passed.");
    }

    private static void expect(int expected, int actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
