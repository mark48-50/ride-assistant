package com.example.rideassistant;

public final class FuelEstimateTest {
    public static void main(String[] args) {
        near(FuelEstimate.mileage(50), 62.5);
        near(FuelEstimate.mileage(50, 72, 58), 72);
        near(FuelEstimate.mileage(70), 55);
        check(FuelEstimate.mileage(30) < FuelEstimate.mileage(50), "Slow riding matched peak mileage.");
        check(FuelEstimate.mileage(50) > FuelEstimate.mileage(65)
                && FuelEstimate.mileage(65) > FuelEstimate.mileage(67.5)
                && FuelEstimate.mileage(67.5) > FuelEstimate.mileage(70)
                && FuelEstimate.mileage(70) > FuelEstimate.mileage(85)
                && FuelEstimate.mileage(85) > FuelEstimate.mileage(100), "Mileage did not fall as speed rose.");
        double economy = 62.5, fast = 55;
        near(FuelEstimate.segmentLitres(50, 50, 2000, economy, fast), 50 * 2 / 3600.0 / economy);
        near(FuelEstimate.segmentLitres(0, 0, 2000, economy, fast), 0);
        double hardPull = FuelEstimate.segmentLitres(20, 50, 2000, economy, fast);
        double steadyRateDuringPull = FuelEstimate.segmentLitres(50, 20, 2000, economy, fast);
        check(hardPull > 2 * steadyRateDuringPull, "Hard acceleration did not increase fuel use.");
        double slowPullExtra = FuelEstimate.segmentLitres(20, 50, 3000, economy, fast)
                - FuelEstimate.segmentLitres(50, 20, 3000, economy, fast);
        check(hardPull - steadyRateDuringPull > slowPullExtra, "Effort did not depend on acceleration rate.");
        near(FuelEstimate.segmentLitres(40, 40.8, 500, economy, fast),
                FuelEstimate.segmentLitres(40.8, 40, 500, economy, fast));
        near(FuelEstimate.segmentLitres(20, 100, 1000, economy, fast),
                FuelEstimate.segmentLitres(100, 20, 1000, economy, fast));
        near(FuelEstimate.segmentLitres(20, 50, 4200, economy, fast),
                FuelEstimate.segmentLitres(50, 20, 4200, economy, fast));
        near(FuelEstimate.segmentLitres(20, 50, 5400, economy, fast), 0);
        near(FuelEstimate.litres(0, 0), 0);
        near(FuelEstimate.refillLitres(true, 500, 111), 500.0 / 111);
        near(FuelEstimate.refillLitres(false, 4.5, 111), 4.5);
        near(FuelEstimate.remainingRange(0.5), 27.5);
        near(FuelEstimate.tankMileage(12, 0.3, 55), 40);
        near(FuelEstimate.tankMileage(2, 0.05, 55), 5 / (0.05 + 3.0 / 55));
        near(FuelEstimate.tankMileage(0, 0, 55), 55);
        near(FuelEstimate.daysRemaining(2, FuelEstimate.mileage(50)), 3.125);
        near(FuelEstimate.daysRemaining(2, FuelEstimate.mileage(70)), 2.75);
        near(FuelEstimate.daysRemaining(2, 0), 2.75);
        near(FuelEstimate.daysRemaining(0, 0), 0);
        if (!Double.isNaN(FuelEstimate.daysRemaining(-1, 62.5))) {
            throw new AssertionError("Unknown inputs produced a fuel-days estimate.");
        }
        near(FuelEstimate.tankFraction(2, 8), 0.25);
        near(FuelEstimate.tankFraction(10, 8), 1);
        near(FuelEstimate.tankFraction(-1, 8), 0);
        near(FuelEstimate.tankFraction(3, 0), 0);
        if (!FuelEstimate.needsRefill(0.5, 27.5) || FuelEstimate.needsRefill(1, 30)
                || FuelEstimate.needsRefill(-1, 30)) throw new AssertionError("Incorrect reserve warning boundary");
        System.out.println("Fuel curve, acceleration, GPS gap, reserve and refill checks passed.");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }

    private static void near(double reading, double expected) {
        if (Math.abs(reading - expected) > 0.000001) throw new AssertionError(reading + " != " + expected);
    }
}
