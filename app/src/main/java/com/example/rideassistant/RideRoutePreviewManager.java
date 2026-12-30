package com.example.rideassistant;

import android.widget.FrameLayout;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;
import org.json.JSONArray;
import org.json.JSONObject;

/** A saved ride's existing street map inside the landscape Ride Data panel. */
final class RideRoutePreviewManager extends SimpleViewManager<RideRoutePreviewManager.Preview> {
    @Override public String getName() { return "RideRoutePreview"; }

    @Override protected Preview createViewInstance(ThemedReactContext context) {
        return new Preview(context);
    }

    @ReactProp(name = "rideId") public void setRideId(Preview view, String id) {
        view.show(id);
    }

    @Override public void onDropViewInstance(Preview view) {
        view.clear();
        super.onDropViewInstance(view);
    }

    static final class Preview extends FrameLayout {
        private int generation;

        Preview(ThemedReactContext context) { super(context); }

        void clear() {
            generation++;
            for (int i = 0; i < getChildCount(); i++) {
                if (getChildAt(i) instanceof TripStreetMap)
                    ((TripStreetMap) getChildAt(i)).destroy();
            }
            removeAllViews();
        }

        void show(String id) {
            clear();
            if (id == null || id.isEmpty()) return;
            int request = generation;
            new Thread(() -> {
                RideRouteView.Prepared prepared = null;
                double average = 0;
                try {
                    JSONArray rides = new JSONArray(RideStore.read(SecurePrefs.ride(getContext())));
                    for (int i = 0; i < rides.length(); i++) {
                        JSONObject ride = rides.getJSONObject(i);
                        if (!id.endsWith(":" + ride.optLong("start"))) continue;
                        JSONArray points = ride.optJSONArray("route");
                        if (points != null && points.length() > 1) {
                            prepared = new RideRouteView.Prepared(points);
                            average = ride.optDouble("average", 0);
                        }
                        break;
                    }
                } catch (Exception ignored) { }
                RideRouteView.Prepared route = prepared;
                double rideAverage = average;
                post(() -> {
                    if (generation != request || route == null) return;
                    addView(new RideRouteView(getContext(), route, rideAverage),
                            new FrameLayout.LayoutParams(-1, -1));
                    if (TripStreetMap.available(getContext()))
                        addView(new TripStreetMap(getContext(), route, rideAverage),
                                new FrameLayout.LayoutParams(-1, -1));
                });
            }, "ride-preview-loader").start();
        }
    }
}
