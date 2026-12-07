package com.example.rideassistant;

final class FuelEstimate {
    static final float DEFAULT_PRICE = 111;
    static final float DEFAULT_REMINDER_KM = 30;
    static final int DAILY_DISTANCE_KM = 40;
    static final float DEFAULT_ECONOMY = 62.5f;
    static final float DEFAULT_FAST = 55f;
    private static final double RESERVE_MILEAGE = 55;

    static double mileage(double kmh) {
        return mileage(kmh, DEFAULT_ECONOMY, DEFAULT_FAST);
    }

    static double mileage(double kmh, double economy, double fast) {
        if (kmh <= 65) return economy;
        if (kmh >= 70) return fast;
        return economy + (fast - economy) * (kmh - 65) / 5;
    }

    static double litres(double distanceKm, double kmh) {
        return distanceKm / mileage(kmh);
    }

    static double litres(double distanceKm, double kmh, double economy, double fast) {
        return distanceKm / mileage(kmh, economy, fast);
    }

    static double remainingRange(double litres) {
        return litres * RESERVE_MILEAGE;
    }

    static double remainingRange(double litres, double fastMileage) {
        return litres * fastMileage;
    }

    static double daysRemaining(double remainingLitres, double recentKmPerLitre) {
        if (remainingLitres < 0) return Double.NaN;
        double mileage = recentKmPerLitre > 0 && Double.isFinite(recentKmPerLitre)
                ? recentKmPerLitre : RESERVE_MILEAGE;
        return remainingLitres * mileage / DAILY_DISTANCE_KM;
    }

    static double daysRemaining(double remainingLitres, double recentKmPerLitre, double dailyKm) {
        if (dailyKm <= 0 || remainingLitres < 0) return Double.NaN;
        return remainingLitres * recentKmPerLitre / dailyKm;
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
