package com.example.rideassistant;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONException;

final class RideRouteView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final long[] times;
    private final double[] lat, lon, speed;
    private final double average;

    RideRouteView(Context context, JSONArray route, double average) throws JSONException {
        super(context);
        this.average = average;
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
        setContentDescription("GPS route. Mint dot marks start, coral dot marks end. "
                + "Amber lines mark moving stretches below the ride average.");
    }

    private boolean connected(int i) { return times[i] - times[i - 1] <= 5000; }

    private boolean slow(int i) {
        double pace = (speed[i - 1] + speed[i]) / 2;
        return pace > 2 && pace < average;
    }

    long belowAverageMillis() {
        long total = 0;
        for (int i = 1; i < times.length; i++) {
            if (connected(i) && slow(i)) total += times[i] - times[i - 1];
        }
        return total;
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xff10161b);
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
            if (!connected(i)) continue;
            paint.setColor(slow(i) ? 0xffffa452 : 0xff30f2e4);
            canvas.drawLine(
                    (float) (getWidth() / 2.0 + (lon[i - 1] - centerLon) * scale * longitudeScale),
                    (float) (getHeight() / 2.0 - (lat[i - 1] - centerLat) * scale),
                    (float) (getWidth() / 2.0 + (lon[i] - centerLon) * scale * longitudeScale),
                    (float) (getHeight() / 2.0 - (lat[i] - centerLat) * scale), paint);
        }
        float radius = 5 * getResources().getDisplayMetrics().density;
        paint.setColor(0xff64f3ac);
        canvas.drawCircle((float) (getWidth() / 2.0 + (lon[0] - centerLon) * scale * longitudeScale),
                (float) (getHeight() / 2.0 - (lat[0] - centerLat) * scale), radius, paint);
        int end = times.length - 1;
        paint.setColor(0xfff46049);
        canvas.drawCircle((float) (getWidth() / 2.0 + (lon[end] - centerLon) * scale * longitudeScale),
                (float) (getHeight() / 2.0 - (lat[end] - centerLat) * scale), radius, paint);
    }
}
