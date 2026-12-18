package com.example.rideassistant;

public final class SpeedPolicyTest {
    private static void expect(SpeedPolicy.Band actual, SpeedPolicy.Band expected) {
        if (actual != expected) throw new AssertionError(actual + " != " + expected);
    }
    public static void main(String[] args) {
        SpeedPolicy policy = new SpeedPolicy();
        expect(policy.update(20, 0), SpeedPolicy.Band.SLOW);
        expect(policy.update(40, 1000), SpeedPolicy.Band.SLOW);
        expect(policy.update(50, 2000), SpeedPolicy.Band.SLOW);
        expect(policy.update(51, 3000), SpeedPolicy.Band.SLOW);
        expect(policy.pendingBand(3000), SpeedPolicy.Band.FAST);
        if (policy.switchAt(3000) != 8000) throw new AssertionError("Incorrect fast deadline");
        expect(policy.update(51, 7999), SpeedPolicy.Band.SLOW);
        expect(policy.update(51, 8000), SpeedPolicy.Band.FAST);
        expect(policy.pendingBand(8000), null);
        expect(policy.update(45, 9000), SpeedPolicy.Band.FAST);
        expect(policy.update(25, 10000), SpeedPolicy.Band.SLOW);
        expect(policy.update(0, 11000), SpeedPolicy.Band.SLOW);
        expect(policy.pendingBand(11000), SpeedPolicy.Band.STOPPED);
        expect(policy.update(0, 15999), SpeedPolicy.Band.SLOW);
        expect(policy.update(0, 16000), SpeedPolicy.Band.STOPPED);
        policy.update(10, 17000);
        if (policy.canApply(SpeedPolicy.Band.STOPPED)) throw new AssertionError("Pause while moving");
        policy.update(0, 18000);
        expect(policy.pendingBand(18000), SpeedPolicy.Band.STOPPED);
        policy.update(0, 22999);
        if (policy.canApply(SpeedPolicy.Band.STOPPED)) throw new AssertionError("Second stop paused early");
        policy.update(0, 23000);
        if (!policy.canApply(SpeedPolicy.Band.STOPPED)) throw new AssertionError("Second stop did not pause");
        expect(policy.update(25, 24000), SpeedPolicy.Band.SLOW);
        System.out.println("Ride speed policy passed.");
    }
}
