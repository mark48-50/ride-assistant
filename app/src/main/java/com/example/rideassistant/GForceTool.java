package com.example.rideassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.hardware.*;
import android.os.SystemClock;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

final class GForceTool implements SensorEventListener {
    private final Activity activity;
    private final SensorManager manager;
    private final float[] filtered = new float[3];
    private TextView reading;
    private double peak;
    private long lastDraw;
    private boolean initialized;

    GForceTool(Activity activity) {
        this.activity = activity;
        manager = activity.getSystemService(SensorManager.class);
    }

    void show() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad, pad, pad);
        TextView help = new TextView(activity);
        help.setText("Mount the phone firmly. X, Y and Z follow the phone’s orientation.");
        content.addView(help);
        reading = new TextView(activity);
        reading.setText("Waiting for motion sensor…");
        reading.setTextSize(20);
        content.addView(reading);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("G-force meter")
                .setView(content).setPositiveButton("Reset peak", null).setNegativeButton("Close", null).create();
        dialog.setOnShowListener(unused -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                peak = 0;
                render();
            });
            Sensor sensor = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
            if (sensor == null || !manager.registerListener(this, sensor, 20000)) {
                reading.setText("Linear acceleration sensor unavailable.");
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            }
        });
        dialog.setOnDismissListener(unused -> { if (manager != null) manager.unregisterListener(this); });
        dialog.show();
    }

    @Override public void onSensorChanged(SensorEvent event) {
        for (int i = 0; i < 3; i++) {
            filtered[i] = initialized ? .75f * filtered[i] + .25f * event.values[i] : event.values[i];
        }
        initialized = true;
        peak = Math.max(peak, magnitude());
        long now = SystemClock.uptimeMillis();
        if (now - lastDraw >= 150) {
            lastDraw = now;
            render();
        }
    }

    private double magnitude() {
        return Math.sqrt(filtered[0] * filtered[0] + filtered[1] * filtered[1]
                + filtered[2] * filtered[2]) / SensorManager.GRAVITY_EARTH;
    }

    private void render() {
        double g = SensorManager.GRAVITY_EARTH;
        reading.setText(String.format(Locale.getDefault(), "Live %.2f g · Peak %.2f g\nX %+.2f · Y %+.2f · Z %+.2f",
                magnitude(), peak, filtered[0] / g, filtered[1] / g, filtered[2] / g));
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
