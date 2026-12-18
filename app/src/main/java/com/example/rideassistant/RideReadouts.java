package com.example.rideassistant;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.facebook.react.ReactRootView;
import java.util.Objects;

/** The Ride tab's clock, ride status, trip odometer and highest speed, drawn by React Native. */
final class RideReadouts extends FrameLayout {
    private final ReactRootView root;
    private final TextView fallback;
    private String clock = "", status = "", distance = "0.00", highest = "0.0 km/h";
    private boolean animate;

    RideReadouts(Activity activity) {
        super(activity);
        root = RideReact.of(activity).mount("RideReadouts", properties());
        if (root != null) {
            fallback = null;
            addView(root, new LayoutParams(-1, -1));
        } else {
            fallback = new TextView(activity);
            fallback.setTextColor(0xfff3f7f5);
            fallback.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            addView(fallback, new LayoutParams(-1, -1));
            render();
        }
    }

    void update(String clock, String status, String distance, String highest, boolean animate) {
        if (Objects.equals(this.clock, clock) && Objects.equals(this.status, status)
                && Objects.equals(this.distance, distance) && Objects.equals(this.highest, highest)
                && this.animate == animate) return;
        this.clock = clock;
        this.status = status;
        this.distance = distance;
        this.highest = highest;
        this.animate = animate;
        if (root != null) root.setAppProperties(properties());
        else render();
    }

    void close() {
        if (root != null) root.unmountReactApplication();
    }

    private void render() {
        if (fallback != null) {
            fallback.setText(clock + (status.isEmpty() ? "" : "   " + status) + "\n"
                    + "Trip odometer " + distance + " km   Highest speed " + highest);
        }
    }

    private Bundle properties() {
        Bundle props = new Bundle();
        props.putString("clock", clock);
        props.putString("status", status);
        props.putString("distance", distance);
        props.putString("highest", highest);
        props.putBoolean("animate", animate);
        return props;
    }
}
