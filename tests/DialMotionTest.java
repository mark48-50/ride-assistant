package com.example.rideassistant;

public final class DialMotionTest {
    public static void main(String[] args) {
        DialMotion motion = new DialMotion();
        motion.retarget(35, 1000, 10);
        check(motion.speedAt(1016) > 10, "The needle waited before responding.");
        check(motion.speedAt(1330) == 35, "The needle did not reach a measured speed within a third of a second.");
        float previous = 10;
        for (long now = 1010; now <= 1900; now += 10) {
            float value = motion.speedAt(now);
            check(value >= previous && value <= 35, "Needle reversed or overshot.");
            previous = value;
        }
        check(previous == 35 && !motion.hasPending(1900), "Needle did not settle.");
        motion.retarget(35, 2000, previous);
        check(motion.speedAt(2000) == 35 && motion.speedAt(5000) == 35
                && !motion.hasPending(5000), "Repeated speed restarted the needle.");

        motion.retarget(55, 5000, 35);
        float accelerating = motion.speedAt(5200);
        motion.retarget(62, 5200, accelerating);
        check(motion.speedAt(5200) == accelerating && motion.speedAt(5216) > accelerating,
                "A new reading snapped the needle.");
        float slowing = motion.speedAt(5400);
        motion.retarget(0, 5400, slowing);
        check(motion.speedAt(5416) < slowing && motion.speedAt(6300) == 0
                && motion.speedAt(9999) == 0, "Braking did not settle at zero.");
        System.out.println("Dial motion passed immediate response, no overshoot, and steady holds.");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
