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
    static final String PRICE = "fuel_price_per_l";
    static final String REMINDER = "fuel_reminder_km";
    private static final String WARNED = "fuel_warned";
    private static final String CHANNEL = "fuel_reminders";
    private static final int NOTIFICATION_ID = 10;
    private static final int USAGE_WINDOW_DAYS = 7;

    static double recentMileage(String history, LocalDate today, ZoneId zone) {
        LocalDate windowStart = today.minusDays(USAGE_WINDOW_DAYS - 1);
        double totalKm = 0;
        double totalLitres = 0;
        try {
            JSONArray rides = new JSONArray(history);
            for (int i = 0; i < rides.length(); i++) {
                JSONObject ride = rides.optJSONObject(i);
                if (ride == null) continue;
                long end = ride.optLong("end", 0);
                double km = ride.optDouble("distance", 0);
                if (end <= 0 || !(km > 0 && Double.isFinite(km))) continue;
                LocalDate day = Instant.ofEpochMilli(end).atZone(zone).toLocalDate();
                if (day.isAfter(today) || day.isBefore(windowStart)) continue;
                double used = ride.optDouble("fuel_l", 0);
                if (!(used > 0 && Double.isFinite(used))) {
                    // Legacy rides store an average GPS speed but no per-segment fuel total.
                    double average = ride.optDouble("average", 0);
                    if (!(average > 0 && Double.isFinite(average))) continue;
                    used = FuelEstimate.litres(km, average);
                }
                totalKm += km;
                totalLitres += used;
            }
        } catch (JSONException badHistory) {
            return 0;
        }
        return totalLitres > 0 ? totalKm / totalLitres : 0;
    }

    static void logRefill(SharedPreferences prefs, double added, double price, double threshold, double startingFuel) {
        double existing = prefs.getFloat(REMAINING, -1);
        if (existing < 0) existing = startingFuel;
        SharedPreferences.Editor refill = prefs.edit().putFloat(PRICE, (float) price)
                .putFloat(REMINDER, (float) threshold).putFloat("fuel_last_refill_l", (float) added);
        double capacity = prefs.getFloat(CAPACITY, Float.MAX_VALUE);
        if (existing >= 0) {
            refill.putFloat(REMAINING, (float) Math.min(capacity, existing + added));
        }
        refill.apply();
    }

    static void checkReminder(Context context, SharedPreferences prefs) {
        float fuel = prefs.getFloat(REMAINING, -1);
        if (fuel < 0) return;
        int km = (int) Math.floor(FuelEstimate.remainingRange(fuel));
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
        return FuelEstimate.needsRefill(prefs.getFloat(REMAINING, -1),
                prefs.getFloat(REMINDER, FuelEstimate.DEFAULT_REMINDER_KM));
    }
}
