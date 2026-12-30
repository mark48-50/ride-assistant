package com.example.rideassistant;

/** Plain main() checks, matching EarbudModeRemovalTest. */
public class DialRangeTest {
    private static int checks;

    private static void expect(int want, int got) {
        checks++;
        if (want != got) throw new AssertionError("check " + checks + ": expected " + want + ", got " + got);
    }

    public static void main(String[] args) {
        DialRange dial = new DialRange();
        expect(50, dial.update(48, 0, false));
        expect(50, dial.update(48, 14_999, true));
        expect(70, dial.update(48, 15_000, true));
        expect(70, dial.update(120, 40_000, true));      // never beyond 70
        expect(70, dial.update(30, 41_000, true));
        expect(70, dial.update(30, 45_999, true));
        expect(50, dial.update(30, 46_000, true));       // steps down after 5 s, as before

        dial = new DialRange();
        dial.update(90, 0, false);
        expect(50, dial.update(90, 10_000, true));       // no instant jump
        expect(50, dial.update(20, 11_000, true));       // slowing resets the 15 s
        expect(50, dial.update(90, 12_000, true));
        expect(50, dial.update(90, 26_999, true));
        expect(70, dial.update(90, 27_000, true));

        dial = new DialRange();
        dial.update(60, 0, false);
        expect(50, dial.update(60, 20_000, false));      // a GPS gap restarts the timer
        expect(70, dial.update(60, 35_000, true));
        System.out.println("DialRange: " + checks + " checks passed");
    }
}
