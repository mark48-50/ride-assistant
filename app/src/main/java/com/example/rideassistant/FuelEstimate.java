package com.example.rideassistant;

final class FuelEstimate {
    static final float DEFAULT_PRICE = 111;
    static final float DEFAULT_REMINDER_KM = 30;
    static final int DAILY_DISTANCE_KM = 40;
    static final float DEFAULT_ECONOMY = 62.5f;
    static final float DEFAULT_FAST = 55f;
    private static final double RESERVE_MILEAGE = 55;
    private static final double MAX_ACCELERATION_KMH_PER_SEC = 45;
    private static final double RANGE_WARMUP_KM = 5;

    static double mileage(double kmh) {
        return mileage(kmh, DEFAULT_ECONOMY, DEFAULT_FAST);
    }

    static double mileage(double kmh, double economy, double fast) {
        double speed = Math.max(0, kmh);
        double at65 = economy / 1.04;
        double at70 = Math.min(at65, fast);
        if (speed <= 50) {
            double belowPeak = (50 - speed) / 50;
            return economy / (1 + 0.32 * belowPeak * belowPeak);
        }
        if (speed <= 65) {
            double abovePeak = (speed - 50) / 15;
            return economy / (1 + 0.04 * abovePeak * abovePeak);
        }
        if (speed < 70) {
            double blend = (speed - 65) / 5;
            return 1 / ((1 - blend) / at65 + blend / at70);
        }
        double speedRatio = speed / 70;
        return at70 / (1 + 0.35 * (speedRatio * speedRatio - 1));
    }

    static double litres(double distanceKm, double kmh) {
        return distanceKm / mileage(kmh);
    }

    static double litres(double distanceKm, double kmh, double economy, double fast) {
        return distanceKm / mileage(kmh, economy, fast);
    }

    static double segmentLitres(double fromKmh, double toKmh, long elapsedMs,
            double economy, double fast) {
        if (elapsedMs <= 0 || elapsedMs > 5000) return 0;
        double meanSpeed = (fromKmh + toKmh) / 2;
        // Blend endpoint and midpoint fuel rates so crossing a speed band is gradual.
        double steady = elapsedMs / 21_600_000.0 * (fromKmh / mileage(fromKmh, economy, fast)
                + 4 * meanSpeed / mileage(meanSpeed, economy, fast)
                + toKmh / mileage(toKmh, economy, fast));
        double gain = toKmh - fromKmh;
        double rate = gain * 1000 / elapsedMs;
        if (gain <= 1 || rate <= 2 || rate > MAX_ACCELERATION_KMH_PER_SEC || elapsedMs > 3000) {
            return steady;
        }
        // Kinetic energy rises with speed squared. The coefficient approximates
        // fuel for that extra work and rises further during hard acceleration.
        double confidence = Math.min(1, (rate - 2) / 3);
        double effort = Math.max(0, Math.min(1, (rate - 4) / 10));
        double energyGain = (gain - 1) * (fromKmh + toKmh);
        return steady + confidence * energyGain * (0.00000075 + 0.00000065 * effort);
    }

    static double remainingRange(double litres) {
        return litres * RESERVE_MILEAGE;
    }

    static double remainingRange(double litres, double fastMileage) {
        return litres * fastMileage;
    }

    static double tankMileage(double km, double litresUsed, double fallback) {
        if (km <= 0 || litresUsed <= 0) return fallback;
        double fallbackKm = Math.max(0, RANGE_WARMUP_KM - km);
        return (km + fallbackKm) / (litresUsed + fallbackKm / fallback);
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
