package com.example.rideassistant;

/** Portable checks for measured fuel and distance; no estimated fuel input. */
public final class MileageCalcTest {
    private static int checks;
    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(MileageCalc.litres("1,25") == 1.25, "decimal comma");
        check(MileageCalc.litres(" .5 ") == 0.5, "trimmed decimal");
        check(Double.isNaN(MileageCalc.litres("-1")), "negative input");
        check(Double.isNaN(MileageCalc.litres("not fuel")), "invalid input");
        check(MileageCalc.tankProblem(3, 9) == null, "valid amount");
        check(MileageCalc.tankProblem(10, 9) != null, "tank overflow");
        check(MileageCalc.fromUsed(1.99, 0.5, 9).error != null, "distance too little");
        check(MileageCalc.fromUsed(20, 0.19, 9).error != null, "fuel too little");
        check(MileageCalc.fromUsed(20, 10, 9).error != null, "fuel exceeds tank");
        check(MileageCalc.fromUsed(100, 0.2, 9).error != null, "implausible mileage");
        check(MileageCalc.fromAmounts(60, 3, 3, 9).error != null, "no fuel used");
        check(MileageCalc.fromAmounts(60, 3, 4, 9).error != null, "fuel rose");
        MileageCalc.Result result = MileageCalc.fromAmounts(60, 3, 2, 9);
        check(result.error == null && result.litres == 1 && result.kmPerLitre == 60, "measured mileage");
        check(MileageCalc.fromUsed(55, 1, 9).kmPerLitre == 55, "direct fuel used");
        System.out.println("MileageCalc: " + checks + " checks passed");
    }
}
