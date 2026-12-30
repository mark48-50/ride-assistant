package com.example.rideassistant;

/** Plain Java checks, no test library: compile with the two classes under test and run main. */
public final class EarbudModeRemovalTest {
    private static int checks;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        for (String key : new String[] {"buds_mode", "buds_manual_override", "buds_next_mode",
                "buds_switch_at", "buds_support_AA:BB:CC:DD:EE:FF"}) {
            check(RetiredPreferences.matches(key), "should remove " + key);
        }
        for (String key : new String[] {"ride_history", "fuel_remaining_l", "fuel_capacity_l", "adaptive_dial",
                "status", "ride_started", "live_speed", "last_distance"}) {
            check(!RetiredPreferences.matches(key), "should keep " + key);
        }

        // Speed still drives the music volume and the stop pause.
        SpeedPolicy policy = new SpeedPolicy();
        check(policy.update(30, 0) == SpeedPolicy.Band.SLOW, "slow applies at once");
        check(policy.canApply(SpeedPolicy.Band.SLOW), "slow can apply");
        check(policy.update(60, 1000) == SpeedPolicy.Band.SLOW, "fast waits");
        check(!policy.canApply(SpeedPolicy.Band.SLOW), "old band held while changing");
        check(policy.update(60, 6000) == SpeedPolicy.Band.FAST, "fast after 5 s");
        check(policy.update(0, 7000) == SpeedPolicy.Band.FAST, "stop waits");
        check(policy.update(0, 12000) == SpeedPolicy.Band.STOPPED, "stopped after 5 s");
        check(policy.canApply(SpeedPolicy.Band.STOPPED), "stop can apply");
        policy.resetCandidate();
        check(!policy.canApply(SpeedPolicy.Band.STOPPED), "a GPS gap needs a fresh stop");
        check(SpeedPolicy.Band.SLOW.volume == 35 && SpeedPolicy.Band.FAST.volume == 80, "volumes unchanged");
        System.out.println(checks + " checks passed");
    }
}
