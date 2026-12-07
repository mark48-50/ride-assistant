package com.example.rideassistant;

final class FuelEstimate {
    static final float DEFAULT_PRICE = 111;
    static final float DEFAULT_REMINDER_KM = 30;
    static final int DAILY_DISTANCE_KM = 40;
    private static final double RESERVE_MILEAGE = 55;

    static double mileage(double kmh) {
        if (kmh <= 65) return 62.5;
        if (kmh >= 70) return RESERVE_MILEAGE;
        return 62.5 - (kmh - 65) * 1.5;
    }

    static double litres(double distanceKm, double kmh) {
        return distanceKm / mileage(kmh);
    }

    static double remainingRange(double litres) {
        return litres * RESERVE_MILEAGE;
    }

    static double daysRemaining(double remainingLitres, double recentKmPerLitre) {
        if (remainingLitres < 0) return Double.NaN;
        double mileage = recentKmPerLitre > 0 && Double.isFinite(recentKmPerLitre)
                ? recentKmPerLitre : RESERVE_MILEAGE;
        return remainingLitres * mileage / DAILY_DISTANCE_KM;
    }

    static boolean needsRefill(double litres, double reminderKm) {
        return litres >= 0 && remainingRange(litres) <= reminderKm;
    }

    static float tankFraction(double litres, double capacity) {
        if (capacity <= 0 || litres < 0) return 0;
        return (float) Math.min(1, litres / capacity);
    }

    static double refillLitres(boolean byAmount, double entered, double price) {
        return byAmount ? entered / price : entered;
    }
}
