package com.example.rideassistant;

/** Replays speed samples through the dial animation and checks the GPS status text. */
public class SpeedDisplayTest {
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        // Speeds read from the rider's recording (braking), then an acceleration, one fix per 500 ms.
        float[] samples = {68, 66, 63, 61, 61, 60, 57, 51, 43, 37, 33, 33, 41, 50, 57, 58};
        DialMotion dial = new DialMotion();
        float shown = samples[0];
        dial.retarget(shown, 0, shown, 500);
        long worst = 0;
        for (int i = 1; i < samples.length; i++) {
            long start = i * 500L;
            float from = shown, to = samples[i];
            dial.retarget(to, start, shown, 500);
            long settled = -1;
            for (long t = start; t < start + 500; t += 8) {
                shown = dial.speedAt(t);
                check(shown >= Math.min(from, to) - 0.01f && shown <= Math.max(from, to) + 0.01f,
                        "overshoot at sample " + i + ": " + shown);
                if (settled < 0 && Math.abs(shown - to) < 0.5f) settled = t - start;
            }
            check(settled >= 0, "sample " + i + " not reached before the next fix");
            worst = Math.max(worst, settled);
        }
        System.out.println("Worst time to within 0.5 km/h: " + worst + " ms");
        check(DialMotion.duration(100) == 120 && DialMotion.duration(1000) == 350, "duration limits");
        check(GpsStatus.label(false, false, 0, -1).isEmpty(), "idle");
        check(GpsStatus.label(true, false, 0, -1).equals("Waiting for GPS"), "waiting");
        check(GpsStatus.label(true, true, 3001, 4).startsWith("Signal lost"), "lost");
        check(GpsStatus.label(true, true, 200, 4).startsWith("Good"), "good");
        check(GpsStatus.label(true, true, 200, 18).startsWith("Fair"), "fair");
        check(GpsStatus.label(true, true, 200, 40).startsWith("Weak"), "weak");
        System.out.println("SpeedDisplay: " + checks + " checks passed");
    }
}
