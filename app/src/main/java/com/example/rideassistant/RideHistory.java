package com.example.rideassistant;

import android.content.SharedPreferences;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class RideHistory {
    static final String KEY = "ride_history";
    static final String PAUSED_AT = "ride_timer_paused_at";
    static final String PAUSED_TOTAL = "ride_timer_paused_total";

    static long duration(long start, long pausedAt, long pausedTotal, long now) {
        return Math.max(0, (pausedAt > 0 ? Math.min(now, pausedAt) : now) - start - pausedTotal);
    }

    static long duration(SharedPreferences prefs, long start, long now) {
        return duration(start, prefs.getLong(PAUSED_AT, 0), prefs.getLong(PAUSED_TOTAL, 0), now);
    }

    static boolean recoverInterruptedRide(SharedPreferences prefs) {
        if (!prefs.contains("ride_started") || SpeedService.hasRunningSession()) return false;
        SharedPreferences.Editor saved = prefs.edit().remove("ride_started")
                .remove("ride_moving_since").remove("ride_moving_wall").remove("live_fix")
                .remove("live_speed").remove("buds_manual_override").remove("buds_switch_at")
                .remove("buds_next_mode").remove("dial_expanded")
                .remove(DialRange.KEY).remove(RideAudio.RESUME_UNTIL).remove(PAUSED_AT).remove(PAUSED_TOTAL);
        long movement = prefs.getLong("ride_moving_since", -1);
        long fix = prefs.getLong("live_fix", -1);
        long elapsedNow = android.os.SystemClock.elapsedRealtime();
        boolean hasTotals = movement > 0 && fix >= movement && prefs.contains("live_top");
        if (hasTotals) {
            long duration = duration(prefs, movement, fix);
            long start = prefs.getLong("ride_moving_wall", -1);
            if (start < 0 && fix <= elapsedNow) {
                start = System.currentTimeMillis() - (elapsedNow - movement);
            }
            float distance = prefs.getFloat("live_distance", 0);
            float average = prefs.getFloat("live_average", 0);
            float top = prefs.getFloat("live_top", 0);
            saved.putLong("last_duration", duration).putFloat("last_distance", distance)
                    .putFloat("last_average", average).putFloat("last_top", top);
            if (start > 0) append(prefs, saved, start, start + (fix - movement), duration,
                    distance, average, top, new JSONArray(), prefs.getFloat("live_fuel_l", -1),
                    prefs.getFloat("live_fuel_price", FuelEstimate.DEFAULT_PRICE));
        }
        saved.apply();
        return hasTotals;
    }

    static void append(SharedPreferences prefs, SharedPreferences.Editor editor,
            long start, long end, long duration, double distance, double average, double top,
            JSONArray route, double fuelLitres, double fuelPrice) {
        try {
            JSONArray rides = new JSONArray(RideStore.read(prefs));
            JSONObject ride = new JSONObject().put("start", start).put("end", end)
                    .put("duration", duration).put("distance", distance)
                    .put("average", average).put("top", top).put("route", route);
            if (fuelLitres >= 0) {
                ride.put("fuel_l", fuelLitres).put("fuel_cost", fuelLitres * fuelPrice);
                if (prefs.contains("live_fuel_model")) ride.put("fuel_model", prefs.getInt("live_fuel_model", 0));
            }
            rides.put(ride);
            RideStore.put(prefs, editor, rides.toString());
        } catch (JSONException error) {
            Log.e("RideAssistant", "Could not save ride history", error);
        }
    }
}
