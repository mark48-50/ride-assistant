package com.example.rideassistant;

import android.content.SharedPreferences;

final class MileageTest {
    static final String ACTIVE = "mileage_test_active";
    static final String KM = "mileage_test_km";
    static final String STEADY = "mileage_test_steady";
    static final String VARYING = "mileage_test_varying";
    static final String EVENTS = "mileage_test_events";
    private static final String ACCELERATING = "mileage_test_accelerating";
    private static final String LAST_FIX = "mileage_test_last_fix";
    static final String METHOD = "mileage_test_method";
    static final String START_LITRES = "mileage_test_start_litres";
    static final String RESULT = "mileage_test_result";

    static void start(SharedPreferences prefs) {
        prefs.edit().putBoolean(ACTIVE, true).putFloat(KM, 0).putFloat(STEADY, 0)
                .putFloat(VARYING, 0).putInt(EVENTS, 0).remove(ACCELERATING).remove(LAST_FIX).apply();
    }

    /** The distance counter starts at 0 km; only recorded riding adds to it. */
    static void start(SharedPreferences prefs, String method, double startLitres) {
        start(prefs);
        prefs.edit().putString(METHOD, method).putFloat(START_LITRES, (float) startLitres)
                .remove(RESULT).apply();
    }

    /** Ends the test if the entry is believable; otherwise leaves it running and says why. */
    static String finish(SharedPreferences prefs, String entry, double capacity) {
        String method = prefs.getString(METHOD, "approx");
        double km = prefs.getFloat(KM, 0);
        double amount = MileageCalc.litres(entry);
        double startLitres = prefs.getFloat(START_LITRES, 0);
        MileageCalc.Result result = "measured".equals(method)
                ? MileageCalc.fromAmounts(km, startLitres, amount, capacity)
                : MileageCalc.fromUsed(km, amount, capacity);
        if (result.error != null) return result.error;
        boolean estimated = "approx".equals(method);
        String fuel = "measured".equals(method)
                ? String.format(java.util.Locale.US, "Start %.2f L, end %.2f L", startLitres, amount)
                : estimated ? "Approximate amount" : "Full tank to full tank";
        String text = String.format(java.util.Locale.US,
                "%s result: %.1f km/L\nDistance 0.00 → %.2f km · Fuel used %.2f L\n%s",
                estimated ? "Estimated" : "Measured", result.kmPerLitre, km, result.litres, fuel);
        prefs.edit().remove(ACTIVE).putString(RESULT, text).apply();
        return null;
    }

    static void cancel(SharedPreferences prefs) {
        prefs.edit().remove(ACTIVE).remove(METHOD).remove(START_LITRES).apply();
    }

    static void record(SharedPreferences prefs, SharedPreferences.Editor update,
                       double previous, double speed, long interval, double km) {
        if (!prefs.getBoolean(ACTIVE, false)) return;
        long fix = android.os.SystemClock.elapsedRealtime();
        long gap = fix - prefs.getLong(LAST_FIX, -10_000);
        double acceleration = (speed - previous) / 3.6 * 1000 / interval;
        boolean strong = previous > 2 && acceleration >= 1.5 && interval >= 350;
        boolean continuing = gap >= 0 && gap <= 5000 && prefs.getBoolean(ACCELERATING, false);
        if (strong && !continuing) update.putInt(EVENTS, prefs.getInt(EVENTS, 0) + 1);
        update.putBoolean(ACCELERATING, strong).putLong(LAST_FIX, fix);
        String category = Math.abs(acceleration) <= .35 && previous > 2 && speed > 2 ? STEADY : VARYING;
        update.putFloat(KM, prefs.getFloat(KM, 0) + (float) km)
                .putFloat(category, prefs.getFloat(category, 0) + (float) km);
    }
}
