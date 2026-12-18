package com.example.rideassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Picture;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONException;

final class RideRouteView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Picture contours = new Picture();
    private final long[] times;
    private final double[] lat, lon;
    private final Prepared route;
    private final double average;

    static final class Prepared {
        final long[] times;
        final double[] lat, lon, speed;

        boolean connected(int i) {
            return RouteSegments.connected(times, i);
        }

        boolean slow(int i, double average) {
            return RouteSegments.slow(speed, i, average);
        }

        Prepared(JSONArray route) throws JSONException {
            times = new long[route.length()];
            lat = new double[times.length];
            lon = new double[times.length];
            speed = new double[times.length];
            for (int i = 0; i < times.length; i++) {
                JSONArray point = route.getJSONArray(i);
                times[i] = point.getLong(0);
                lat[i] = point.getInt(1);
                lon[i] = point.getInt(2);
                speed[i] = point.getInt(3) / 10.0;
            }
        }
    }

    RideRouteView(Context context, JSONArray route, double average) throws JSONException {
        this(context, new Prepared(route), average);
    }

    RideRouteView(Context context, Prepared route, double average) {
        super(context);
        this.average = average;
        times = route.times;
        lat = route.lat;
        lon = route.lon;
        this.route = route;
        setContentDescription("GPS route. Mint dot marks start, coral dot marks end. "
                + "Amber lines mark moving stretches below the ride average.");
    }

    long belowAverageMillis() {
        long total = 0;
        for (int i = 1; i < times.length; i++) {
            if (route.connected(i) && route.slow(i, average)) total += times[i] - times[i - 1];
        }
        return total;
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawPicture(contours);
        if (times.length < 2) return;
        double minLat = lat[0], maxLat = lat[0], minLon = lon[0], maxLon = lon[0];
        for (int i = 1; i < times.length; i++) {
            minLat = Math.min(minLat, lat[i]); maxLat = Math.max(maxLat, lat[i]);
            minLon = Math.min(minLon, lon[i]); maxLon = Math.max(maxLon, lon[i]);
        }
        double longitudeScale = Math.max(0.01, Math.cos(Math.toRadians((minLat + maxLat) / 200000)));
        double scale = Math.min(getWidth() * 0.84 / Math.max(1, (maxLon - minLon) * longitudeScale),
                getHeight() * 0.84 / Math.max(1, maxLat - minLat));
        double centerLon = (minLon + maxLon) / 2, centerLat = (minLat + maxLat) / 2;
        paint.setStrokeWidth(4 * getResources().getDisplayMetrics().density);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i < times.length; i++) {
            if (!route.connected(i)) continue;
            paint.setColor(RideTheme.color(getContext(), route.slow(i, average) ? "warn" : "mint"));
            canvas.drawLine(
                    (float) (getWidth() / 2.0 + (lon[i - 1] - centerLon) * scale * longitudeScale),
                    (float) (getHeight() / 2.0 - (lat[i - 1] - centerLat) * scale),
                    (float) (getWidth() / 2.0 + (lon[i] - centerLon) * scale * longitudeScale),
                    (float) (getHeight() / 2.0 - (lat[i] - centerLat) * scale), paint);
        }
        float radius = 5 * getResources().getDisplayMetrics().density;
        marker(canvas, (float) (getWidth() / 2.0 + (lon[0] - centerLon) * scale * longitudeScale),
                (float) (getHeight() / 2.0 - (lat[0] - centerLat) * scale), radius, RideTheme.accent(getContext()));
        int end = times.length - 1;
        marker(canvas, (float) (getWidth() / 2.0 + (lon[end] - centerLon) * scale * longitudeScale),
                (float) (getHeight() / 2.0 - (lat[end] - centerLat) * scale), radius, AnimatedIcon.RED);
    }

    private void marker(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(0xffe0f1ed);
        canvas.drawCircle(x, y, radius + 2, paint);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (w <= 0 || h <= 0) return;
        Canvas texture = contours.beginRecording(w, h);
        texture.drawColor(RideTheme.light(getContext()) ? RideTheme.panel(getContext()) : 0xff101e1f);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(RideTheme.light(getContext()) ? RideTheme.line(getContext()) : 0xff244442);
        line.setStrokeWidth(getResources().getDisplayMetrics().density * .85f);
        line.setStyle(Paint.Style.STROKE);
        Path contour = new Path();
        for (int field = 0; field < 3; field++) {
            float cx = (field == 0 ? .14f : field == 1 ? .56f : .91f) * w;
            float cy = (field == 0 ? .05f : field == 1 ? .88f : .34f) * h;
            for (int ring = 1; ring <= 7; ring++) {
                contour.rewind();
                for (int i = 0; i <= 128; i++) {
                    double angle = 2 * Math.PI * i / 128;
                    double ripple = 1 + .17 * Math.sin(3 * angle + field * 2) + .09 * Math.cos(5 * angle - field);
                    float x = cx + (float) (ring * w * .049 * ripple * Math.cos(angle));
                    float y = cy + (float) (ring * h * .079 * ripple * Math.sin(angle));
                    if (i == 0) contour.moveTo(x, y); else contour.lineTo(x, y);
                }
                contour.close();
                texture.drawPath(contour, line);
            }
        }
        contours.endRecording();
    }
}
