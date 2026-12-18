package com.example.rideassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.function.Supplier;

final class PerformanceTool {
    private static final double START_KMH = 1.0;
    private static final double FINISH_KMH = 60.0;
    private static final long MAX_GAP_MS = 2000;
    private final Activity activity;
    private final Supplier<GpsMode.Meter> source;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long previousMs, startedAt;
    private double previousSpeed;
    private boolean armed, stationary;
    private TextView output;
    private final Runnable update = new Runnable() {
        @Override public void run() {
            sample(source.get().latest);
            main.postDelayed(this, 50);
        }
    };

    PerformanceTool(Activity activity, Supplier<GpsMode.Meter> source) {
        this.activity = activity;
        this.source = source;
    }

    void show() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        output = new TextView(activity);
        output.setText("0–60 km/h\nFor a closed course. Arm while stopped. Timing starts at 1 km/h.");
        content.addView(output);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Performance timer")
                .setView(content).setPositiveButton("Arm", null).setNegativeButton("Close", null).create();
        dialog.setOnShowListener(unused -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    armed = true;
                    stationary = false;
                    previousMs = startedAt = 0;
                    output.setText("Armed · Waiting for a reliable stationary fix");
                }));
        dialog.setOnDismissListener(unused -> main.removeCallbacks(update));
        dialog.show();
        main.post(update);
    }

    private void sample(Location fix) {
        if (!armed) return;
        long now = SystemClock.elapsedRealtime();
        long ms = fix == null ? 0 : fix.getElapsedRealtimeNanos() / 1000000;
        if (startedAt != 0 && now - previousMs > MAX_GAP_MS) {
            armed = false;
            output.setText("GPS signal lost. Run cancelled.");
            return;
        }
        if (fix == null || now - ms > MAX_GAP_MS || ms <= previousMs || !fix.hasSpeed()
                || (fix.hasSpeedAccuracy() && fix.getSpeedAccuracyMetersPerSecond() > 2)) return;
        double speed = fix.getSpeed() * 3.6;
        if (previousMs != 0 && ms - previousMs > MAX_GAP_MS) stationary = false;
        if (startedAt == 0) {
            if (speed < START_KMH) {
                stationary = true;
                output.setText("Armed · Ready");
            } else if (stationary && previousMs != 0) {
                startedAt = crossing(previousMs, ms, previousSpeed, speed, START_KMH);
            }
        }
        if (startedAt != 0) {
            if (speed >= FINISH_KMH) {
                long finish = crossing(previousMs, ms, previousSpeed, speed, FINISH_KMH);
                output.setText(String.format(Locale.getDefault(), "0–60 km/h · %.2f s\nGPS timing starts at 1 km/h.",
                        (finish - startedAt) / 1000.0));
                armed = false;
            } else {
                output.setText(String.format(Locale.getDefault(), "%.1f km/h · %.2f s",
                        speed, (ms - startedAt) / 1000.0));
            }
        }
        previousMs = ms;
        previousSpeed = speed;
    }

    private static long crossing(long before, long after, double low, double high, double threshold) {
        if (high <= low) return after;
        double fraction = Math.max(0, Math.min(1, (threshold - low) / (high - low)));
        return before + Math.round(fraction * (after - before));
    }
}
