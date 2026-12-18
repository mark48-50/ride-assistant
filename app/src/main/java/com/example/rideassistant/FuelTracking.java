package com.example.rideassistant;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class FuelTracking {
    static final String REMAINING = "fuel_remaining_l";
    static final String CAPACITY = "fuel_capacity_l";
    private static final String LAST_REFILL_L = "fuel_last_refill_l";
    private static final String REFILL_AT = "fuel_refill_at";
    private static final String KM_SINCE_REFILL = "fuel_since_refill_km";
    private static final String LITRES_SINCE_REFILL = "fuel_since_refill_l";
    static final String LEARN_MILEAGE = "fuel_learn_from_full_tanks";
    private static final String FULL_TANK_BASELINE = "fuel_full_tank_baseline";
    static final String ECONOMY = "bike_economy_kmpl";
    static final String FAST = "bike_fast_kmpl";
    static float economy(SharedPreferences prefs) { return prefs.getFloat(ECONOMY, FuelEstimate.DEFAULT_ECONOMY); }
    static float fast(SharedPreferences prefs) { return prefs.getFloat(FAST, FuelEstimate.DEFAULT_FAST); }
    static final String PRICE = "fuel_price_per_l";
    static final String REMINDER = "fuel_reminder_km";
    static final int FUEL_MODEL = 1;
    private static final String WARNED = "fuel_warned";
    private static final String CHANNEL = "fuel_reminders";
    private static final int NOTIFICATION_ID = 10;
    private static final int USAGE_WINDOW_DAYS = 7;

    static boolean hasFullWeek(String history, LocalDate today, ZoneId zone) {
        try {
            JSONArray rides = new JSONArray(history);
            long earliest = Long.MAX_VALUE;
            for (int i = 0; i < rides.length(); i++) {
                JSONObject ride = rides.optJSONObject(i);
                if (ride != null && ride.optDouble("distance", 0) > 0) {
                    earliest = Math.min(earliest, ride.optLong("start", Long.MAX_VALUE));
                }
            }
            return earliest != Long.MAX_VALUE
                    && !Instant.ofEpochMilli(earliest).atZone(zone).toLocalDate()
                    .plusDays(USAGE_WINDOW_DAYS - 1).isAfter(today);
        } catch (JSONException invalid) {
            return false;
        }
    }

    static double averageDailyKm(String history, LocalDate today, ZoneId zone) {
        try {
            JSONArray rides = new JSONArray(history);
            LocalDate latest = null;
            double totalKm = 0;
            for (int i = 0; i < rides.length(); i++) {
                JSONObject ride = rides.optJSONObject(i);
                if (ride == null) continue;
                double km = ride.optDouble("distance", 0);
                if (!(km > 0 && Double.isFinite(km))) continue;
                LocalDate day = Instant.ofEpochMilli(ride.optLong("end", 0))
                        .atZone(zone).toLocalDate();
                if (day.isAfter(today)) continue;
                if (latest == null || day.isAfter(latest)) {
                    latest = day;
                    totalKm = 0;
                }
                if (day.equals(latest)) totalKm += km;
            }
            return totalKm;
        } catch (JSONException invalid) {
            return 0;
        }
    }

    static void logRefill(SharedPreferences prefs, double added, double price, double threshold, double startingFuel) {
        double existing = prefs.getFloat(REMAINING, -1);
        if (existing < 0) existing = startingFuel;
        SharedPreferences.Editor refill = prefs.edit().putFloat(PRICE, (float) price)
                .putFloat(REMINDER, (float) threshold).putFloat(LAST_REFILL_L, (float) added)
                .putBoolean(FULL_TANK_BASELINE, false);
        startTank(refill, System.currentTimeMillis(), 0, 0);
        double capacity = prefs.getFloat(CAPACITY, Float.MAX_VALUE);
        if (existing >= 0) {
            refill.putFloat(REMAINING, (float) Math.min(capacity, existing + added));
        }
        refill.apply();
    }

    /** Returns a learned mileage only when two full fills bracket enough recorded riding. */
    static MileageLearning.Result logFullTank(SharedPreferences prefs, double added, double price,
                                                double threshold) {
        double capacity = prefs.getFloat(CAPACITY, -1);
        if (!(capacity > 0) || !(added > 0)) return null;
        MileageLearning.Result learned = prefs.getBoolean(LEARN_MILEAGE, false)
                && prefs.getBoolean(FULL_TANK_BASELINE, false)
                ? MileageLearning.fromFullTanks(economy(prefs), fast(prefs), trackedKm(prefs),
                        trackedLitres(prefs), added) : null;
        SharedPreferences.Editor refill = prefs.edit().putFloat(PRICE, (float) price)
                .putFloat(REMINDER, (float) threshold).putFloat(LAST_REFILL_L, (float) added)
                .putFloat(REMAINING, (float) capacity).putBoolean(FULL_TANK_BASELINE, true);
        if (learned != null) refill.putFloat(ECONOMY, (float) learned.economyKmpl)
                .putFloat(FAST, (float) learned.fastKmpl);
        startTank(refill, System.currentTimeMillis(), 0, 0);
        refill.apply();
        return learned;
    }

    private static void startTank(SharedPreferences.Editor update, long time, double km, double litres) {
        update.putLong(REFILL_AT, time).putFloat(KM_SINCE_REFILL, (float) km)
                .putFloat(LITRES_SINCE_REFILL, (float) litres);
    }

    static void correctTankLevel(SharedPreferences prefs, SharedPreferences.Editor update, double litres) {
        update.putFloat(REMAINING, (float) litres);
        if (!prefs.contains(REFILL_AT)) startTank(update, System.currentTimeMillis(), 0, 0);
    }

    static void recordSegment(SharedPreferences prefs, SharedPreferences.Editor update, double km, double litres) {
        if (prefs.contains(REMAINING)) {
            update.putFloat(REMAINING, (float) Math.max(0, prefs.getFloat(REMAINING, 0) - litres));
        }
        if (prefs.contains(REFILL_AT)) {
            update.putFloat(KM_SINCE_REFILL, prefs.getFloat(KM_SINCE_REFILL, 0) + (float) km);
            update.putFloat(LITRES_SINCE_REFILL, prefs.getFloat(LITRES_SINCE_REFILL, 0) + (float) litres);
        }
    }

    static double projectedMileage(SharedPreferences prefs) {
        return FuelEstimate.tankMileage(trackedKm(prefs), trackedLitres(prefs), fast(prefs));
    }

    static float trackedKm(SharedPreferences prefs) { return prefs.getFloat(KM_SINCE_REFILL, 0); }
    static float trackedLitres(SharedPreferences prefs) { return prefs.getFloat(LITRES_SINCE_REFILL, 0); }

    static double remainingRange(SharedPreferences prefs) {
        return FuelEstimate.remainingRange(prefs.getFloat(REMAINING, -1), projectedMileage(prefs));
    }

    static boolean hasRefillBaseline(SharedPreferences prefs) {
        return prefs.contains(REFILL_AT);
    }

    static boolean hasFullTankBaseline(SharedPreferences prefs) {
        return prefs.getBoolean(FULL_TANK_BASELINE, false);
    }

    static void clearRideLedger(SharedPreferences.Editor edit) {
        edit.putFloat(KM_SINCE_REFILL, 0).putFloat(LITRES_SINCE_REFILL, 0)
                .putLong(REFILL_AT, System.currentTimeMillis())
                .putBoolean(FULL_TANK_BASELINE, false);
    }

    static void restoreLegacyRefill(SharedPreferences prefs) {
        if (prefs.contains(REFILL_AT) || prefs.contains("ride_started")) return;
        double current = prefs.getFloat(REMAINING, -1);
        double added = prefs.getFloat(LAST_REFILL_L, 0);
        double price = prefs.getFloat(PRICE, 0);
        if (current <= 0 || added <= 0 || price <= 0) return;
        try {
            JSONArray rides = new JSONArray(RideStore.read(prefs));
            int first = rides.length();
            double booked = 0, km = 0, revised = 0;
            for (int i = first - 1; i >= 0; i--) {
                JSONObject ride = rides.getJSONObject(i);
                double litres = ride.optDouble("fuel_l", 0);
                double distance = ride.optDouble("distance", 0);
                double cost = ride.optDouble("fuel_cost", 0);
                if (!(litres > 0 && distance > 0 && cost > 0)) return;
                // Historical builds saved the refill price in the cost of each ride.
                if (Math.abs(cost / litres - price) > 0.02) break;
                double updated = replayLitres(ride, distance, litres, economy(prefs), fast(prefs));
                ride.put("fuel_l", updated).put("fuel_cost", updated * (cost / litres))
                        .put("fuel_model", FUEL_MODEL);
                booked += litres;
                revised += updated;
                km += distance;
                first = i;
            }
            // With no earlier ride at a different price, the refill boundary is unknown.
            if (first == 0 || first == rides.length()) return;
            long start = rides.getJSONObject(first).optLong("start", 0);
            double afterRefill = current + booked;
            double capacity = prefs.getFloat(CAPACITY, Float.MAX_VALUE);
            if (start <= 0 || afterRefill < added - 0.02 || afterRefill > capacity + 0.02) return;
            SharedPreferences.Editor update = prefs.edit()
                    .putFloat(REMAINING, (float) Math.max(0, Math.min(afterRefill, capacity) - revised));
            RideStore.put(prefs, update, rides.toString());
            startTank(update, start, km, revised);
            update.apply();
        } catch (JSONException invalid) {
            android.util.Log.w("RideAssistant", "Could not restore fuel history", invalid);
        }
    }

    private static double replayLitres(JSONObject ride, double distance, double booked, double economy, double fast) {
        JSONArray points = ride.optJSONArray("route");
        if (ride.optInt("fuel_model", 0) == FUEL_MODEL || points == null) return booked;
        double sampledKm = 0, used = 0;
        for (int i = 1; i < points.length(); i++) {
            JSONArray a = points.optJSONArray(i - 1), b = points.optJSONArray(i);
            if (a == null || b == null || a.length() < 4 || b.length() < 4) continue;
            long dt = b.optLong(0) - a.optLong(0);
            double from = a.optDouble(3) / 10, to = b.optDouble(3) / 10;
            if (dt <= 0 || dt > 5000 || !Double.isFinite(from) || !Double.isFinite(to)
                    || from < 0 || to < 0) continue;
            sampledKm += (from + to) * dt / 7_200_000;
            used += FuelEstimate.segmentLitres(from, to, dt, economy, fast);
        }
        // Scale to the recorded ride distance only when the route samples cover most of it.
        return sampledKm > distance * 0.6 && used > 0 ? used * distance / sampledKm : booked;
    }

    static void checkReminder(Context context, SharedPreferences prefs) {
        float fuel = prefs.getFloat(REMAINING, -1);
        if (fuel < 0) return;
        int km = (int) Math.floor(remainingRange(prefs));
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (!needsRefill(prefs)) {
            if (prefs.getBoolean(WARNED, false)) {
                prefs.edit().remove(WARNED).apply();
                manager.cancel(NOTIFICATION_ID);
            }
            return;
        }
        if (prefs.getBoolean(WARNED, false) || !manager.areNotificationsEnabled()
                || (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Petrol reminders",
                NotificationManager.IMPORTANCE_DEFAULT));
        if (manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return;
        PendingIntent open = PendingIntent.getActivity(context, NOTIFICATION_ID,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(NOTIFICATION_ID, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Refill petrol soon")
                .setContentText(km + " km remaining")
                .setContentIntent(open).setAutoCancel(true).build());
        prefs.edit().putBoolean(WARNED, true).apply();
    }

    static boolean needsRefill(SharedPreferences prefs) {
        return prefs.getFloat(REMAINING, -1) >= 0
                && remainingRange(prefs) <= prefs.getFloat(REMINDER, FuelEstimate.DEFAULT_REMINDER_KM);
    }
}
