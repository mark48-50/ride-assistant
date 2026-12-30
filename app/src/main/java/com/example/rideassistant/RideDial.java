package com.example.rideassistant;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import com.facebook.react.ReactRootView;

final class RideDial extends FrameLayout {
    private final SpeedGauge nativeDial;
    private final ReactRootView reactDial;
    private final android.view.View skeleton;
    private int range, sweepId;
    private float speed, forecast, braking;
    private long fix = -1;
    private String clock = "", status = "", gps = "", distance = "0.00", highest = "0.0 km/h";
    private boolean animate;
    private boolean adaptive;
    private Bundle controls;
    private Bundle music = new Bundle(), buds = new Bundle();

    RideDial(Activity activity, int range, boolean adaptive) {
        super(activity);
        this.range = range;
        this.adaptive = adaptive;
        reactDial = RideReact.REACT_UI
                ? RideReact.of(activity).mount("RideInstrumentPanel", properties()) : null;
        nativeDial = reactDial == null ? new SpeedGauge(activity, range) : null;
        addView(reactDial != null ? reactDial : nativeDial, new LayoutParams(-1, -1));
        if (reactDial != null) {
            // The RN bridge/JS bundle takes a visible beat to boot before its first real paint;
            // cover that gap with an instant native placeholder instead of a blank screen, and
            // drop it as soon as real data arrives (or after a bounded wait either way).
            skeleton = Skeleton.shimmer(activity);
            addView(skeleton, new LayoutParams(-1, -1));
            dismissWhenDrawn(100);
        } else {
            skeleton = null;
        }
    }

    // React adds its first child only once it has really drawn; give up after 5s.
    private void dismissWhenDrawn(int tries) {
        if (((android.view.ViewGroup) reactDial).getChildCount() > 0 || tries == 0) Skeleton.dismiss(skeleton);
        else postDelayed(() -> dismissWhenDrawn(tries - 1), 50);
    }

    void setRange(int next) {
        if (range == next) return;
        range = next;
        if (nativeDial != null) nativeDial.setRange(next);
        else update();
    }

    void setSpeed(float value, long timestamp) {
        if (nativeDial != null) {
            nativeDial.setSpeed(value, timestamp);
            return;
        }
        if ((timestamp < 0 && fix < 0) || (timestamp >= 0 && timestamp <= fix)) return;
        long interval = fix < 0 || timestamp < 0 ? 0 : timestamp - fix;
        float next = timestamp < 0 ? 0 : Math.max(0, value);
        braking = SpeedForecast.brakingStrength(speed, next, interval);
        forecast = SpeedForecast.target(speed, next, interval);
        speed = next;
        fix = timestamp;
        update();
    }

    void sweep() {
        if (nativeDial != null) nativeDial.sweep();
        else {
            sweepId++;
            update();
        }
    }

    void close() {
        if (reactDial != null) reactDial.unmountReactApplication();
    }

    boolean includesReadouts() {
        return reactDial != null;
    }

    void setAdaptive(boolean enabled) {
        if (adaptive == enabled) return;
        adaptive = enabled;
        if (reactDial != null) update();
    }

    void setControls(boolean riding, boolean mileageActive, Bundle fuel) {
        Bundle next = new Bundle();
        next.putBoolean("riding", riding);
        next.putBoolean("mileageActive", mileageActive);
        next.putBundle("fuel", fuel);
        if (controls != null && controls.getBoolean("riding") == riding
                && controls.getBoolean("mileageActive") == mileageActive
                && sameFuel(controls.getBundle("fuel"), fuel)) return;
        controls = next;
        if (reactDial != null) update();
    }

    void setMedia(Bundle music, Bundle buds) {
        if (sameFuel(this.music, music) && sameFuel(this.buds, buds)) return;
        this.music = new Bundle(music);
        this.buds = new Bundle(buds);
        if (reactDial != null) update();
    }

    private static boolean sameFuel(Bundle previous, Bundle next) {
        if (previous == null || previous.size() != next.size()) return false;
        for (String key : next.keySet()) {
            if (!java.util.Objects.equals(previous.get(key), next.get(key))) return false;
        }
        return true;
    }

    void setReadouts(String clock, String status, String distance, String highest, boolean animate) {
        if (this.clock.equals(clock) && this.status.equals(status) && this.distance.equals(distance)
                && this.highest.equals(highest) && this.animate == animate) return;
        this.clock = clock;
        this.status = status;
        this.distance = distance;
        this.highest = highest;
        this.animate = animate;
        update();
    }

    private void update() {
        reactDial.setAppProperties(properties());
    }

    void setGps(String value) {
        if (value.equals(gps)) return;
        gps = value;
        if (reactDial != null) update();
    }

    void refresh() {
        if (reactDial != null) update();
    }

    private Bundle properties() {
        Bundle props = new Bundle();
        if (controls != null) props.putAll(controls);
        props.putBundle("music", music);
        props.putBundle("buds", buds);
        props.putInt("range", range);
        props.putBoolean("adaptive", adaptive);
        props.putInt("orange", range == DialRange.LOW ? 25 : range == DialRange.MID ? 40 : 75);
        props.putInt("danger", range == DialRange.LOW ? 40 : range == DialRange.MID ? 55 : 95);
        props.putDouble("speed", speed);
        props.putDouble("fixTime", fix);
        props.putDouble("forecast", forecast);
        props.putDouble("braking", braking);
        props.putInt("sweepId", sweepId);
        props.putString("clock", clock);
        props.putString("status", status);
        props.putString("gps", gps);
        props.putString("distance", distance);
        props.putString("highest", highest);
        props.putBoolean("animate", animate);
        props.putBoolean("light", RideTheme.light(getContext()));
        props.putBoolean("bigDial", RideReact.REACT_UI);
        props.putBoolean("landscape", RideReact.REACT_UI
                && getContext().getResources().getConfiguration().orientation
                == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
        return props;
    }
}
