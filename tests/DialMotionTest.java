package com.example.rideassistant;

public final class DialMotionTest {
    public static void main(String[] args) {
        DialMotion motion = new DialMotion();
        motion.retarget(35, 1000, 10);
        check(motion.speedAt(1016) > 10, "The needle waited before responding.");
        check(motion.speedAt(1330) > 18 && motion.speedAt(1330) < 35,
                "The needle should keep moving between GPS fixes.");
        float previous = 10;
        for (long now = 1010; now <= 2800; now += 10) {
            float value = motion.speedAt(now);
            check(value >= previous && value <= 35, "Needle reversed or overshot.");
            previous = value;
        }
        check(previous == 35 && !motion.hasPending(2800), "Needle did not settle.");
        motion.retarget(35, 2800, previous);
        check(motion.speedAt(2800) == 35 && motion.speedAt(5000) == 35
                && !motion.hasPending(5000), "Repeated speed restarted the needle.");

        DialMotion traffic = new DialMotion();
        DialMotion cruise = new DialMotion();
        traffic.retarget(30, 1000, 20, 1000);
        cruise.retarget(65, 1000, 55, 1000);
        check(traffic.speedAt(1100) - 20 > cruise.speedAt(1100) - 55,
                "Traffic should respond faster than cruising.");
        check(traffic.hasPending(2100) && cruise.hasPending(2100),
                "Needle stopped before the next GPS fix.");

        motion.retarget(55, 5000, 35);
        float accelerating = motion.speedAt(5200);
        motion.retarget(62, 5200, accelerating);
        check(motion.speedAt(5200) == accelerating && motion.speedAt(5216) > accelerating,
                "A new reading snapped the needle.");
        float slowing = motion.speedAt(5400);
        motion.retarget(0, 5400, slowing);
        check(motion.speedAt(5416) < slowing && motion.speedAt(7600) == 0
                && motion.speedAt(9999) == 0, "Braking did not settle at zero.");
        check(SpeedForecast.target(15, 27, 1000) == 30, "Acceleration lead was not capped.");
        check(SpeedForecast.target(68, 59, 1000) < 59, "Braking lead did not respond at cruising speed.");
        check(SpeedForecast.target(42, 55, 1000) == 55, "Prediction continued at cruising speed.");
        check(SpeedForecast.target(12, 3, 1000) == 3 && SpeedForecast.target(20, 0, 1000) == 0,
                "Prediction interfered with the measured stop.");
        check(SpeedForecast.target(15, 27, 2500) == 27, "A GPS gap was used to predict speed.");
        check(SpeedForecast.brakingStrength(58, 56, 1000) == 0,
                "Cruising variation incorrectly triggered quick braking.");
        check(SpeedForecast.brakingStrength(54.7f, 22.4f, 3000) == 0,
                "A GPS gap incorrectly triggered quick braking.");
        DialMotion oldBraking = new DialMotion();
        DialMotion braking = new DialMotion();
        float strength = SpeedForecast.brakingStrength(54.7f, 22.4f, 2001);
        oldBraking.retarget(22.4f, 1000, 54.7f, 2000);
        braking.retarget(22.4f, 1000, 54.7f, 2000, strength);
        check(braking.speedAt(1000) == 54.7f && braking.speedAt(1500) < oldBraking.speedAt(1500),
                "Ride 8 braking did not get faster smoothly.");
        previous = 54.7f;
        for (long now = 1016; now <= 3000; now += 16) {
            float value = braking.speedAt(now);
            check(value <= previous && value >= 22.4f, "Quick braking reversed or overshot.");
            previous = value;
        }
        System.out.println("Dial motion passed immediate response, no overshoot, and steady holds.");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
