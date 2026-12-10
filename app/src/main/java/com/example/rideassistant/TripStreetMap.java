package com.example.rideassistant;

import android.content.Context;
import android.content.pm.PackageManager;
import android.view.MotionEvent;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.GoogleMapOptions;
import com.google.android.gms.maps.MapView;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.gms.maps.model.PolylineOptions;

/** Interactive street map for the trip dialog. Only the visible ride creates a map. */
final class TripStreetMap extends MapView {
    static boolean available(Context context) {
        try {
            android.os.Bundle meta = context.getPackageManager().getApplicationInfo(
                    context.getPackageName(), PackageManager.GET_META_DATA).metaData;
            String key = meta == null ? null : meta.getString("com.google.android.geo.API_KEY");
            return key != null && !key.trim().isEmpty()
                    && GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
                    == ConnectionResult.SUCCESS;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    TripStreetMap(Context context, RideRouteView.Prepared route, double average) {
        super(context, new GoogleMapOptions().liteMode(false));
        setContentDescription("Street map of the recorded ride. Pinch to zoom and drag to explore. "
                + "Amber marks below-average speed.");
        onCreate(null);
        onResume();
        getMapAsync(map -> {
            // Map readiness and view measurement can finish in either order.
            if (getWidth() > 0 && getHeight() > 0) drawTrack(map, route, average);
            else addOnLayoutChangeListener(new OnLayoutChangeListener() {
                @Override public void onLayoutChange(android.view.View v, int l, int t, int r,
                        int b, int oldL, int oldT, int oldR, int oldB) {
                    if (r == l || b == t) return;
                    removeOnLayoutChangeListener(this);
                    drawTrack(map, route, average);
                }
            });
        });
    }

    private void drawTrack(GoogleMap map, RideRouteView.Prepared route, double average) {
        map.getUiSettings().setMapToolbarEnabled(false);
        map.getUiSettings().setZoomGesturesEnabled(true);
        map.getUiSettings().setScrollGesturesEnabled(true);
        map.getUiSettings().setZoomControlsEnabled(true);
        map.setMapStyle(MapStyleOptions.loadRawResourceStyle(getContext(), R.raw.trip_street_style));
        float density = getResources().getDisplayMetrics().density;
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        LatLng[] points = new LatLng[route.times.length];
        for (int i = 0; i < route.times.length; i++) {
            LatLng point = new LatLng(route.lat[i] / 100000d, route.lon[i] / 100000d);
            bounds.include(point);
            points[i] = point;
        }
        RouteSegments.visit(route.times, route.speed, average, (start, end, below) -> {
            PolylineOptions line = new PolylineOptions()
                    .color(below ? 0xffffa452 : 0xff30f2e4).width(4 * density);
            for (int i = start; i <= end; i++) line.add(points[i]);
            map.addPolyline(line);
        });
        LatLng first = points[0], last = points[points.length - 1];
        if (first.equals(last)) {
            pin(map, first, "Start and end", BitmapDescriptorFactory.HUE_CYAN);
        } else {
            pin(map, first, "Start", BitmapDescriptorFactory.HUE_CYAN);
            pin(map, last, "End", BitmapDescriptorFactory.HUE_RED);
        }
        LatLngBounds area = bounds.build();
        int padding = Math.min(Math.round(32 * density), Math.min(getWidth(), getHeight()) / 4);
        map.moveCamera(area.southwest.equals(area.northeast)
                ? CameraUpdateFactory.newLatLngZoom(first, 16f)
                : CameraUpdateFactory.newLatLngBounds(area, padding));
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                || event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        return super.dispatchTouchEvent(event);
    }

    private static void pin(GoogleMap map, LatLng point, String title, float hue) {
        map.addMarker(new MarkerOptions().position(point).title(title)
                .icon(BitmapDescriptorFactory.defaultMarker(hue)));
    }
}
