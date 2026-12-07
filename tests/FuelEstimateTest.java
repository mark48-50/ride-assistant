package com.example.rideassistant;

public final class FuelEstimateTest {
    public static void main(String[] args) {
        near(FuelEstimate.mileage(50), 62.5);
        near(FuelEstimate.mileage(65), 62.5);
        near(FuelEstimate.mileage(67.5), 58.75);
        near(FuelEstimate.mileage(70), 55);
        near(FuelEstimate.mileage(85), 55);
        near(FuelEstimate.mileage(30), 62.5);
        near(FuelEstimate.mileage(100), 55);
        double used = FuelEstimate.litres(30, 60) + FuelEstimate.litres(22, 75);
        near(used, 0.88);
        near(used * FuelEstimate.DEFAULT_PRICE, 97.68);
        near(FuelEstimate.litres(0, 0), 0);
        near(FuelEstimate.refillLitres(true, 500, 111), 500.0 / 111);
        near(FuelEstimate.refillLitres(false, 4.5, 111), 4.5);
        near(FuelEstimate.remainingRange(0.5), 27.5);
        near(FuelEstimate.daysRemaining(2, FuelEstimate.mileage(60)), 3.125);
        near(FuelEstimate.daysRemaining(2, FuelEstimate.mileage(80)), 2.75);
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
        System.out.println("Fuel speed bands, litres and cost passed.");
    }

    private static void near(double reading, double expected) {
        if (Math.abs(reading - expected) > 0.000001) throw new AssertionError(reading + " != " + expected);
    }
}
