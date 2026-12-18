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

    static void start(SharedPreferences prefs) {
        prefs.edit().putBoolean(ACTIVE, true).putFloat(KM, 0).putFloat(STEADY, 0)
                .putFloat(VARYING, 0).putInt(EVENTS, 0).remove(ACCELERATING).remove(LAST_FIX).apply();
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
