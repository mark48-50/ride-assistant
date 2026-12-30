package com.example.rideassistant;

import java.util.Locale;

/** Mileage from fuel the rider measured. It never reads the app's own fuel estimate. */
final class MileageCalc {
    static final double MIN_LITRES = 0.2, MAX_LITRES = 30, MIN_KM = 2, MIN_KMPL = 10, MAX_KMPL = 150;

    static final class Result {
        final String error;
        final double litres, kmPerLitre;
        private Result(String error, double litres, double kmPerLitre) {
            this.error = error;
            this.litres = litres;
            this.kmPerLitre = kmPerLitre;
        }
    }

    private static Result fail(String why) { return new Result(why, 0, 0); }

    /** Accepts "1.05" or "1,05"; returns NaN for anything else. */
    static double litres(String text) {
        if (text == null) return Double.NaN;
        String value = text.trim().replace(',', '.');
        if (!value.matches("\\d{1,3}(\\.\\d{1,3})?|\\.\\d{1,3}")) return Double.NaN;
        return Double.parseDouble(value);
    }

    /** Checks an amount of fuel in the tank; capacity is 0 when the rider has not set it. */
    static String tankProblem(double litres, double capacity) {
        if (Double.isNaN(litres)) return "Enter the fuel in litres, for example 3.5.";
        if (litres <= 0) return "The starting fuel must be more than 0 L.";
        double limit = capacity > 0 ? capacity : MAX_LITRES;
        if (litres > limit) return String.format(Locale.US, "That is more than the %.1f L the tank holds.", limit);
        return null;
    }

    static Result fromAmounts(double km, double startLitres, double endLitres, double capacity) {
        String problem = tankProblem(startLitres, capacity);
        if (problem != null) return fail(problem);
        if (Double.isNaN(endLitres)) return fail("Enter the fuel left in litres, for example 2.5.");
        if (endLitres >= startLitres)
            return fail("The fuel left must be less than the starting amount, otherwise no fuel was used.");
        return fromUsed(km, startLitres - endLitres, capacity);
    }

    static Result fromUsed(double km, double used, double capacity) {
        if (Double.isNaN(used)) return fail("Enter the fuel used in litres, for example 1.0.");
        if (used <= 0) return fail("Fuel used must be more than 0 L.");
        if (used < MIN_LITRES) return fail("Less than 0.2 L is too little to measure reliably. Ride further first.");
        double limit = capacity > 0 ? capacity : MAX_LITRES;
        if (used > limit) return fail(String.format(Locale.US, "That is more than the %.1f L the tank holds.", limit));
        if (!(km >= MIN_KM)) return fail(String.format(Locale.US,
                "Only %.2f km is recorded. Record at least %.0f km before finishing.", km, MIN_KM));
        double kmpl = km / used;
        if (kmpl < MIN_KMPL || kmpl > MAX_KMPL) return fail(String.format(Locale.US,
                "%.2f km on %.2f L is %.1f km/L, outside the believable %.0f–%.0f km/L. Check the amount, "
                        + "and that the whole ride was recorded.", km, used, kmpl, MIN_KMPL, MAX_KMPL));
        return new Result(null, used, kmpl);
    }
}
