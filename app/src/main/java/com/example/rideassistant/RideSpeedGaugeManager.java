package com.example.rideassistant;

import android.content.Context;
import android.os.SystemClock;
import android.widget.FrameLayout;
import com.facebook.react.bridge.ReadableMap;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;

/** Draws the established Android instrument inside the React Native ride screen. */
final class RideSpeedGaugeManager extends SimpleViewManager<RideSpeedGaugeManager.GaugeHost> {
    @Override public String getName() { return "RideSpeedGauge"; }

    @Override protected GaugeHost createViewInstance(ThemedReactContext context) {
        return new GaugeHost(context);
    }

    @ReactProp(name = "reading") public void setReading(GaugeHost view, ReadableMap reading) {
        if (reading != null) view.setReading(reading);
    }

    static final class GaugeHost extends FrameLayout {
        private final SpeedGauge gauge;
        private double lastFixTime = Double.NaN;
        private float lastDemoSpeed = Float.NaN;
        private boolean demo;
        private int lastSweepId = Integer.MIN_VALUE;

        GaugeHost(Context context) {
            super(context);
            gauge = new SpeedGauge(context, DialRange.LOW);
            addView(gauge, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        void setReading(ReadableMap reading) {
            int range = reading.hasKey("range") ? reading.getInt("range") : DialRange.LOW;
            int sweepId = reading.hasKey("sweepId") ? reading.getInt("sweepId") : 0;
            float speed = reading.hasKey("speed") ? (float) reading.getDouble("speed") : 0;
            double fixTime = reading.hasKey("fixTime") ? reading.getDouble("fixTime") : -1;
            boolean isDemo = reading.hasKey("demo") && reading.getBoolean("demo");

            gauge.setRange(range);
            if (lastSweepId != Integer.MIN_VALUE && sweepId != lastSweepId) gauge.sweep();
            lastSweepId = sweepId;

            if (isDemo) {
                if (!demo || Float.compare(speed, lastDemoSpeed) != 0) {
                    gauge.setSpeed(speed, SystemClock.elapsedRealtime());
                }
                lastDemoSpeed = speed;
            } else if (demo || Double.compare(fixTime, lastFixTime) != 0) {
                if (demo) gauge.setSpeed(0, -1);
                gauge.setSpeed(speed, fixTime < 0 ? -1 : (long) fixTime);
                lastFixTime = fixTime;
            }
            demo = isDemo;
        }
    }
}
