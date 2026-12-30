package com.example.rideassistant;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.facebook.react.ReactRootView;
import java.util.Arrays;

/** Hosts the React Native navigation metrics while Android owns the active ride and navigation state. */
final class NavigationMetrics extends FrameLayout {
    private ReactRootView root;
    private ReactRootView odometer;
    private ViewGroup odometerContainer;
    private TextView fallback;
    private TextView fallbackDistance;
    private boolean mounted;
    private String[] values;
    private String distance = "0.00";
    private final boolean landscape;

    NavigationMetrics(Activity activity) {
        this(activity, false);
    }

    NavigationMetrics(Activity activity, boolean landscape) {
        super(activity);
        this.landscape = landscape;
    }

    /** Mounts the React views the first time the page is shown, into the shared runtime. */
    void resume(Activity activity) {
        if (mounted) return;
        mounted = true;
        RideReact react = RideReact.of(activity);
        root = react.mount("RideNavigationMetrics", properties());
        if (root == null) {
            fallback = plainText(activity);
            addView(fallback, new LayoutParams(-1, -1));
            if (odometerContainer != null) {
                fallbackDistance = plainText(activity);
                odometerContainer.addView(fallbackDistance, new LayoutParams(-1, -1));
            }
            renderFallback();
            return;
        }
        addView(root, new LayoutParams(-1, -1));
        if (odometerContainer != null) {
            odometer = react.mount("RideNavigationOdometer", distanceProperties());
            if (odometer != null) odometerContainer.addView(odometer, new LayoutParams(-1, -1));
        }
    }

    /** The shared runtime follows the activity's lifecycle, so there is nothing to pause here. */
    void pause(Activity activity) {}

    void close() {
        if (root != null) root.unmountReactApplication();
        if (odometer != null) odometer.unmountReactApplication();
        root = null;
        odometer = null;
    }

    private static TextView plainText(Activity activity) {
        TextView view = new TextView(activity);
        view.setTextColor(0xffe8f1f1);
        view.setGravity(android.view.Gravity.CENTER);
        return view;
    }

    void attachOdometer(ViewGroup container) {
        odometerContainer = container;
    }

    void updateDistance(String next) {
        if (distance.equals(next)) return;
        distance = next;
        if (odometer != null) odometer.setAppProperties(distanceProperties());
        renderFallback();
    }

    private Bundle distanceProperties() {
        Bundle props = new Bundle();
        props.putString("distance", distance);
        return props;
    }

    void update(String remaining, String eta, String speed, String time, String highest, String minutes) {
        String[] next = {remaining, eta, speed, time, highest, minutes};
        if (Arrays.equals(values, next)) return;
        values = next;
        if (root != null) root.setAppProperties(properties());
        renderFallback();
    }

    private void renderFallback() {
        if (fallback != null && values != null) {
            fallback.setText(values[0] + " left  ·  ETA " + values[1] + "\n"
                    + values[2] + " live  ·  " + values[3] + "  ·  " + values[4] + " highest"
                    + (values[5].isEmpty() ? "" : "  ·  " + values[5]));
        }
        if (fallbackDistance != null) fallbackDistance.setText("Odometer  " + distance + " km");
    }

    private Bundle properties() {
        Bundle props = new Bundle();
        props.putBoolean("landscape", landscape);
        if (values == null) return props;
        String[] keys = {"remaining", "eta", "speed", "time", "highest", "minutes"};
        for (int i = 0; i < keys.length; i++) props.putString(keys[i], values[i]);
        return props;
    }
}
