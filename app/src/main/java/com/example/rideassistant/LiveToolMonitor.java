package com.example.rideassistant;

import android.app.Activity;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.os.SystemClock;
import java.util.Locale;
import java.util.function.Supplier;

/** Sensor and GPS work for the React Native tool sheets. Owns no visible Android UI. */
final class LiveToolMonitor implements SensorEventListener {
    private final SensorManager sensors;
    private final Supplier<GpsMode.Meter> source;
    private final float[] filtered = new float[3];
    private String active;
    private String message;
    private long previousMs, startedAt;
    private double previousSpeed, peak;
    private boolean armed, stationary, initialized;

    LiveToolMonitor(Activity activity, Supplier<GpsMode.Meter> source) {
        sensors = activity.getSystemService(SensorManager.class);
        this.source = source;
    }

    void open(String kind) {
        close();
        active = kind;
        if ("performance".equals(kind)) {
            message = "0–60 km/h\nArm while stopped. Timing starts at 1 km/h.";
        } else if ("gforce".equals(kind)) {
            Sensor sensor = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            if (sensor == null || !sensors.registerListener(this, sensor, 20000))
                message = "Linear acceleration sensor unavailable.";
            else message = "Waiting for motion sensor…";
        } else active = null;
    }

    void close() {
        if (sensors != null) sensors.unregisterListener(this);
        active = null;
        armed = false;
    }

    void arm() {
        if (!"performance".equals(active)) return;
        armed = true;
        stationary = false;
        previousMs = startedAt = 0;
        message = "Armed · Waiting for a reliable stationary fix";
    }

    void resetPeak() {
        if (!"gforce".equals(active)) return;
        peak = 0;
        if (initialized) renderForce();
    }

    Bundle snapshot() {
        if ("performance".equals(active)) sample(source.get().latest);
        Bundle result = new Bundle();
        result.putString("text", message == null ? "" : message);
        result.putString("kind", active == null ? "" : active);
        result.putBoolean("armed", armed);
        return result;
    }

    private void sample(Location fix) {
        if (!armed) return;
        long now = SystemClock.elapsedRealtime();
        long ms = fix == null ? 0 : fix.getElapsedRealtimeNanos() / 1000000;
        if (startedAt != 0 && now - previousMs > 2000) {
            armed = false;
            message = "GPS signal lost. Run cancelled.";
            return;
        }
        if (fix == null || now - ms > 2000 || ms <= previousMs || !fix.hasSpeed()
                || fix.hasSpeedAccuracy() && fix.getSpeedAccuracyMetersPerSecond() > 2) return;
        double speed = fix.getSpeed() * 3.6;
        if (previousMs != 0 && ms - previousMs > 2000) stationary = false;
        if (startedAt == 0) {
            if (speed < 1) { stationary = true; message = "Armed · Ready"; }
            else if (stationary && previousMs != 0)
                startedAt = crossing(previousMs, ms, previousSpeed, speed, 1);
        }
        if (startedAt != 0) {
            if (speed >= 60) {
                long finish = crossing(previousMs, ms, previousSpeed, speed, 60);
                message = String.format(Locale.getDefault(), "0–60 km/h · %.2f s\nGPS timing starts at 1 km/h.",
                        (finish - startedAt) / 1000.0);
                armed = false;
            } else message = String.format(Locale.getDefault(), "%.1f km/h · %.2f s",
                    speed, (ms - startedAt) / 1000.0);
        }
        previousMs = ms;
        previousSpeed = speed;
    }

    private static long crossing(long before, long after, double low, double high, double threshold) {
        if (high <= low) return after;
        double fraction = Math.max(0, Math.min(1, (threshold - low) / (high - low)));
        return before + Math.round(fraction * (after - before));
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!"gforce".equals(active)) return;
        for (int i = 0; i < 3; i++)
            filtered[i] = initialized ? .75f * filtered[i] + .25f * event.values[i] : event.values[i];
        initialized = true;
        peak = Math.max(peak, magnitude());
        renderForce();
    }

    private double magnitude() {
        return Math.sqrt(filtered[0] * filtered[0] + filtered[1] * filtered[1]
                + filtered[2] * filtered[2]) / SensorManager.GRAVITY_EARTH;
    }

    private void renderForce() {
        double g = SensorManager.GRAVITY_EARTH;
        message = String.format(Locale.getDefault(), "Live %.2f g · Peak %.2f g\nX %+.2f · Y %+.2f · Z %+.2f",
                magnitude(), peak, filtered[0] / g, filtered[1] / g, filtered[2] / g);
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }
}
