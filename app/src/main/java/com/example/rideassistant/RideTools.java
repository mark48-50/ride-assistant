package com.example.rideassistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.location.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import java.util.Locale;

final class RideTools extends FrameLayout {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final LocationManager provider;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GpsMode.Meter preview = new GpsMode.Meter();
    private final LiveToolMonitor liveTool;
    private final LinearLayout body;
    private final ScrollView nativeScroll;
    private com.facebook.react.ReactRootView reactGrid;
    private final TextView diagnostics;
    private final Button mode;
    private TextView diagnosticsTile, diagnosticsDialogText;
    private boolean visible, listening;
    private boolean openedGrid;
    private boolean satellitesRegistered;
    private int satellites, used;
    private final GnssStatus.Callback gnss = new GnssStatus.Callback() {
        @Override public void onSatelliteStatusChanged(GnssStatus status) {
            satellites = status.getSatelliteCount();
            used = 0;
            for (int i = 0; i < satellites; i++) if (status.usedInFix(i)) used++;
        }
    };
    private final LocationListener listener = new LocationListener() {
        @Override public void onLocationChanged(Location fix) {
            long time = fix.getElapsedRealtimeNanos() / 1000000L;
            preview.add(fix, fix.hasSpeed() && (!fix.hasSpeedAccuracy()
                    || fix.getSpeedAccuracyMetersPerSecond() <= 2)
                    && SystemClock.elapsedRealtime() - time <= 3000);
        }
        @Override public void onProviderEnabled(String name) {}
        @Override public void onProviderDisabled(String name) {}
        @Override public void onStatusChanged(String name, int status, Bundle extras) {}
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            syncListener();
            refresh();
            main.postDelayed(this, 500);
        }
    };

    RideTools(Activity activity, SharedPreferences prefs) {
        super(activity);
        this.activity = activity;
        this.prefs = prefs;
        liveTool = new LiveToolMonitor(activity, this::meter);
        setBackgroundColor(RideTheme.back(activity));
        provider = activity.getSystemService(LocationManager.class);
        nativeScroll = new ScrollView(activity);
        nativeScroll.setFillViewport(true);
        addView(nativeScroll, new FrameLayout.LayoutParams(-1, -1));
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(18), dp(16), dp(24));
        nativeScroll.addView(body);
        if (RideReact.REACT_UI) {
            setFocusableInTouchMode(true);
            TextView heading = title("Tools", 30);
            heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            mode = button("", this::chooseMode);
            mode.setTextColor(RideTheme.ink(activity));
            mode.setBackground(toolBackground());
            diagnostics = new TextView(activity);
            LinearLayout first = toolRow();
            diagnosticsTile = tool(first, "GPS diagnostics", "Waiting for GPS", IconConfig.GPS, this::showDiagnostics);
            tool(first, "Speed converter", "Speed and pace", IconConfig.CONVERTER, () -> calculator(false));
            LinearLayout second = toolRow();
            tool(second, "Trip planner", "Travel time and arrival", IconConfig.PLANNER, () -> calculator(true));
            tool(second, "Performance timer", "Acceleration and distance", IconConfig.TIMER,
                    () -> new PerformanceTool(activity, this::meter).show());
            LinearLayout third = toolRow();
            tool(third, "Ride statistics", "Trends and records", IconConfig.RIDE_DATA, this::statistics);
            tool(third, "Average speed check", "Distance and elapsed time", IconConfig.AVERAGE, this::averageCheck);
            LinearLayout fourth = toolRow();
            tool(fourth, "Speedometer check", "Dashboard vs GPS", IconConfig.SPEEDOMETER, this::compareDash);
            tool(fourth, "G-force meter", "Acceleration and braking", IconConfig.G_FORCE, () -> new GForceTool(activity).show());
            refresh();
            android.os.Bundle props = new android.os.Bundle();
            props.putBoolean("light", RideTheme.light(activity));
            props.putString("gpsState", diagnosticsTile.getText().toString());
            props.putString("gpsMode", GpsMode.NAMES[GpsMode.selected(prefs)]);
            props.putString("gpsDetails", diagnostics.getText().toString());
            props.putInt("gpsModeIndex", GpsMode.selected(prefs));
            reactGrid = RideReact.of(activity).mount("RideToolsGrid", props);
            if (reactGrid != null) {
                nativeScroll.setVisibility(GONE);
                addView(reactGrid, new FrameLayout.LayoutParams(-1, -1));
            }
            return;
        }
        title("Ride tools", 27);
        mode = button("", this::chooseMode);
        title("GPS diagnostics", 21);
        diagnostics = title("", 15);
        button("Speed and pace converter", () -> calculator(false));
        button("Trip planner", () -> calculator(true));
        button("Dash vs GPS", this::compareDash);
        button("Average speed check", this::averageCheck);
        button("Ride statistics", this::statistics);
        button("Performance timer", () -> new PerformanceTool(activity, this::meter).show());
        button("G-force meter", () -> new GForceTool(activity).show());
        refresh();
    }

    void setActive(boolean active) {
        if (visible == active) return;
        visible = active;
        main.removeCallbacks(tick);
        if (active) {
            if (diagnosticsTile != null && !openedGrid) {
                openedGrid = true;
                nativeScroll.requestFocus();
                post(() -> { if (visible) nativeScroll.scrollTo(0, 0); });
            }
            tick.run();
        }
        else {
            liveTool.close();
            stopListener();
            if (satellitesRegistered) provider.unregisterGnssStatusCallback(gnss);
            satellitesRegistered = false;
            satellites = used = 0;
        }
    }

    private boolean allowed() {
        return activity.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void stopListener() {
        if (listening) provider.removeUpdates(listener);
        listening = false;
        preview.reset();
    }

    private void syncListener() {
        if (!allowed()) return;
        try {
            if (!satellitesRegistered) satellitesRegistered = provider.registerGnssStatusCallback(gnss, main);
            if (SpeedService.hasRunningSession()) {
                if (listening) stopListener();
            } else if (!listening && provider.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                provider.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                        GpsMode.interval(GpsMode.selected(prefs)), 0, listener, Looper.getMainLooper());
                listening = true;
            }
        } catch (SecurityException | IllegalArgumentException ignored) {
            if (listening) stopListener();
        }
    }

    private GpsMode.Meter meter() { return SpeedService.hasRunningSession() ? SpeedService.GPS_METER : preview; }

    void openLiveTool(String kind) { liveTool.open(kind); }
    void closeLiveTool() { liveTool.close(); }
    void armLiveTool() { liveTool.arm(); }
    void resetLiveToolPeak() { liveTool.resetPeak(); }
    Bundle liveToolSnapshot() { return liveTool.snapshot(); }

    private void refresh() {
        int selected = GpsMode.selected(prefs);
        mode.setText("GPS mode · " + GpsMode.NAMES[selected]);
        mode.setEnabled(!SpeedService.hasRunningSession());
        GpsMode.Meter meter = meter();
        Location fix = meter.latest;
        String state = !allowed() ? "Precise location permission required"
                : !provider.isProviderEnabled(LocationManager.GPS_PROVIDER) ? "Location is off"
                : fix == null ? "Waiting for GPS" : "Last GPS fix";
        String details = String.format(Locale.getDefault(),
                "%s\nRequested: %.0f Hz · %d ms\nDelivered: %s · Accepted: %s\nSatellites used: %d of %d",
                state, 1000.0 / GpsMode.interval(selected), GpsMode.interval(selected),
                rate(meter.rawHz()), rate(meter.acceptedHz()), used, satellites);
        if (fix != null) {
            details += String.format(Locale.getDefault(), "\nFix age: %.1f s · Position accuracy: ±%.1f m",
                    (SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos()) / 1e9, fix.getAccuracy());
            if (fix.hasSpeedAccuracy()) details += String.format(Locale.getDefault(),
                    "\nSpeed accuracy: ±%.1f km/h", fix.getSpeedAccuracyMetersPerSecond() * 3.6);
        }
        if (meter.deliveryMs >= 0) details += "\nGPS to app: " + meter.deliveryMs + " ms";
        if (SpeedGauge.screenDelayMs >= 0) details += "\nApp to dial settled: " + SpeedGauge.screenDelayMs + " ms";
        details += "\n" + GpsMode.about(selected);
        if (!details.contentEquals(diagnostics.getText())) diagnostics.setText(details);
        if (diagnosticsTile != null && !state.contentEquals(diagnosticsTile.getText())) diagnosticsTile.setText(state);
        if (diagnosticsDialogText != null && !details.contentEquals(diagnosticsDialogText.getText())) {
            diagnosticsDialogText.setText(details);
        }
        if (reactGrid != null) {
            android.os.Bundle props = new android.os.Bundle();
            props.putBoolean("light", RideTheme.light(activity));
            props.putString("gpsState", state);
            props.putString("gpsMode", GpsMode.NAMES[selected]);
            props.putString("gpsDetails", details);
            props.putInt("gpsModeIndex", selected);
            props.putBoolean("gpsModeLocked", SpeedService.hasRunningSession());
            reactGrid.setAppProperties(props);
        }
    }

    void reactAction(String action) {
        if (action.startsWith("mode:")) {
            if (SpeedService.hasRunningSession()) return;
            try {
                int choice = Integer.parseInt(action.substring(5));
                if (choice < 0 || choice >= GpsMode.NAMES.length) return;
                prefs.edit().putInt(GpsMode.KEY, choice).apply();
                stopListener();
                syncListener();
                refresh();
            } catch (NumberFormatException ignored) { }
            return;
        }
        switch (action) {
            case "gps": showDiagnostics(); break;
            case "mode": chooseMode(); break;
            case "converter": calculator(false); break;
            case "planner": calculator(true); break;
            case "performance": new PerformanceTool(activity, this::meter).show(); break;
            case "statistics": statistics(); break;
            case "average": averageCheck(); break;
            case "speedometer": compareDash(); break;
            case "gforce": new GForceTool(activity).show(); break;
            default: break;
        }
    }

    Bundle snapshot(String kind) {
        Bundle data = new Bundle();
        if ("statistics".equals(kind)) {
            try {
                org.json.JSONArray rows = new org.json.JSONArray(RideStore.read(prefs));
                double km = 0, peak = 0, longest = 0;
                for (int i = 0; i < rows.length(); i++) {
                    org.json.JSONObject row = rows.getJSONObject(i);
                    double distance = Math.max(0, row.optDouble("distance", 0));
                    km += distance;
                    longest = Math.max(longest, distance);
                    peak = Math.max(peak, row.optDouble("top", 0));
                }
                data.putString("text", String.format(Locale.getDefault(),
                        "%d saved rides\n%,.2f km total\n%.2f km longest ride\n%.1f km/h highest speed",
                        rows.length(), km, longest, peak));
            } catch (org.json.JSONException invalid) {
                data.putString("text", "Saved ride data could not be read.");
            }
        } else if ("speedometer".equals(kind)) {
            Location fix = meter().latest;
            if (fix == null || !fix.hasSpeed() || SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos() > 3e9
                    || (fix.hasSpeedAccuracy() && fix.getSpeedAccuracyMetersPerSecond() > 2)) {
                data.putString("error", "A fresh, reliable GPS speed is needed.");
            } else {
                data.putDouble("speed", fix.getSpeed() * 3.6);
            }
        }
        return data;
    }

    private void showDiagnostics() {
        TextView reading = new TextView(activity);
        reading.setTextColor(RideTheme.ink(activity));
        reading.setTextSize(15);
        reading.setPadding(dp(24), dp(12), dp(24), dp(12));
        diagnosticsDialogText = reading;
        refresh();
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(reading);
        android.graphics.drawable.GradientDrawable panel = new android.graphics.drawable.GradientDrawable();
        panel.setColor(RideTheme.panel(activity));
        scroll.setBackground(panel);
        ThemedSheet sheet = new ThemedSheet(activity, "GPS diagnostics");
        sheet.view(scroll);
        sheet.button("Close", false, sheet::dismiss);
        sheet.show();
    }

    private LinearLayout toolRow() {
        LinearLayout row = new LinearLayout(activity);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(10);
        body.addView(row, layout);
        return row;
    }

    private TextView tool(LinearLayout row, String name, String description, IconConfig glyph, Runnable open) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setMinimumHeight(dp(150));
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(0, -1, 1);
        if (row.getChildCount() > 0) layout.setMarginStart(dp(10));
        row.addView(card, layout);
        card.setBackground(toolBackground());
        AnimatedIcon icon = new AnimatedIcon(activity, glyph, RideTheme.accent(activity));
        card.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        View spacer = new View(activity);
        spacer.setMinimumHeight(dp(12));
        card.addView(spacer, new LinearLayout.LayoutParams(1, dp(12), 1));
        TextView heading = new TextView(activity);
        heading.setText(name);
        heading.setTextColor(RideTheme.ink(activity));
        heading.setTextSize(16);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        card.addView(heading);
        TextView caption = new TextView(activity);
        caption.setText(description);
        caption.setTextColor(RideTheme.muted(activity));
        caption.setTextSize(12);
        card.addView(caption);
        card.setFocusable(true);
        card.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
        card.setOnClickListener(unused -> {
            icon.cue();
            open.run();
        });
        return caption;
    }

    private android.graphics.drawable.RippleDrawable toolBackground() {
        android.graphics.drawable.GradientDrawable panel = new android.graphics.drawable.GradientDrawable();
        panel.setColor(RideTheme.panel(activity));
        panel.setStroke(dp(1), RideTheme.line(activity));
        panel.setCornerRadius(dp(14));
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3331ead2), panel, null);
    }

    private static String rate(double hz) {
        return hz > 0 ? String.format(Locale.getDefault(), "%.1f Hz", hz) : "—";
    }

    private void chooseMode() {
        ThemedSheet sheet = new ThemedSheet(activity, "GPS mode");
        String[] modes = {"Balanced · 1 Hz", "High accuracy · 2 Hz", "Performance · 10 Hz"};
        for (int index = 0; index < modes.length; index++) {
            final int selected = index;
            sheet.button(modes[index] + (index == GpsMode.selected(prefs) ? " ✓" : ""), false, () -> {
                if (!SpeedService.hasRunningSession()) {
                    prefs.edit().putInt(GpsMode.KEY, selected).apply();
                    stopListener();
                    syncListener();
                    refresh();
                }
                sheet.dismiss();
            });
        }
        sheet.button("Cancel", false, sheet::dismiss);
        sheet.show();
    }

    private void calculator(boolean planner) {
        LinearLayout fields = fields();
        EditText first = number(fields, planner ? "Distance (km)" : "Speed (km/h)");
        EditText second = planner ? number(fields, "Average speed (km/h)") : null;
        EditText breaks = planner ? number(fields, "Breaks (minutes, optional)") : null;
        calculate(planner ? "Trip planner" : "Speed and pace converter", fields, () -> {
            double value = read(first);
            if (!Double.isFinite(value) || value < 0) return "Enter a valid number.";
            if (planner) {
                double speed = read(second);
                double rest = breaks.length() == 0 ? 0 : read(breaks);
                if (!(speed > 0) || !Double.isFinite(speed) || !Double.isFinite(rest) || rest < 0)
                    return "Enter a positive average speed and valid break time.";
                double minutes = value / speed * 60 + rest;
                return String.format(Locale.getDefault(), "%.0f min · Arrival %s", minutes,
                        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                                .format(new java.util.Date(System.currentTimeMillis() + Math.round(minutes * 60000))));
            }
            return String.format(Locale.getDefault(), "%.2f mph · %.2f knots\n%s", value / 1.609344,
                    value / 1.852, value == 0 ? "Pace unavailable at zero speed"
                            : pace(3600 / value) + " /km · " + pace(3600 * 1.609344 / value) + " /mi");
        });
    }

    private static String pace(double seconds) {
        long total = Math.round(seconds);
        return String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60);
    }

    private void compareDash() {
        Location fix = meter().latest;
        if (fix == null || !fix.hasSpeed() || SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos() > 3e9
                || (fix.hasSpeedAccuracy() && fix.getSpeedAccuracyMetersPerSecond() > 2)) {
            message("Dash vs GPS", "A fresh, reliable GPS speed is needed.");
            return;
        }
        final double gps = fix.getSpeed() * 3.6;
        LinearLayout fields = fields();
        EditText dash = number(fields, "Dashboard speed (km/h)");
        calculate(String.format(Locale.getDefault(), "Captured GPS: %.1f km/h", gps), fields, () -> {
            double speed = read(dash);
            return !Double.isFinite(speed) || speed < 0 ? "Enter a valid dashboard speed."
                    : String.format(Locale.getDefault(), "Dash minus GPS: %+.1f km/h", speed - gps);
        });
    }

    private void averageCheck() {
        LinearLayout fields = fields();
        EditText distance = number(fields, "Section distance (km)");
        EditText elapsed = number(fields, "Elapsed time including stops (minutes)");
        EditText limit = number(fields, "Speed limit (km/h)");
        calculate("Average speed check", fields, () -> {
            double km = read(distance), minutes = read(elapsed), max = read(limit);
            if (!Double.isFinite(km) || km < 0 || !(minutes > 0) || !Double.isFinite(minutes)
                    || !(max > 0) || !Double.isFinite(max)) return "Enter distance, elapsed time and speed limit.";
            double avg = km * 60 / minutes;
            return String.format(Locale.getDefault(), "Average: %.1f km/h · %+.1f km/h vs limit", avg, avg - max);
        });
    }

    private void statistics() {
        try {
            org.json.JSONArray rows = new org.json.JSONArray(RideStore.read(prefs));
            double km = 0, peak = 0, longest = 0;
            for (int i = 0; i < rows.length(); i++) {
                org.json.JSONObject row = rows.getJSONObject(i);
                double distance = row.optDouble("distance", 0);
                km += distance;
                longest = Math.max(longest, distance);
                peak = Math.max(peak, row.optDouble("top", 0));
            }
            message("Ride statistics", String.format(Locale.getDefault(),
                    "%d saved rides\n%,.2f km total\n%.2f km longest ride\n%.1f km/h highest speed",
                    rows.length(), km, longest, peak));
        } catch (org.json.JSONException invalid) {
            message("Ride statistics", "Saved ride data could not be read.");
        }
    }

    private interface Result { String get(); }

    private void calculate(String title, LinearLayout fields, Result result) {
        TextView output = new TextView(activity);
        fields.addView(output);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(title).setView(fields)
                .setNegativeButton("Close", null).setPositiveButton("Calculate", null).create();
        dialog.setOnShowListener(unused -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> output.setText(result.get())));
        dialog.show();
    }
    private void message(String title, String text) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(text).setPositiveButton("Close", null).show();
    }
    private LinearLayout fields() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(16));
        return layout;
    }
    private EditText number(LinearLayout parent, String hint) {
        EditText edit = new EditText(activity);
        edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        edit.setHint(hint);
        parent.addView(edit);
        return edit;
    }
    private static double read(EditText edit) {
        try { return Double.parseDouble(edit.getText().toString().trim().replace(',', '.')); }
        catch (NumberFormatException invalid) { return Double.NaN; }
    }
    private TextView title(String text, int size) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(RideTheme.ink(activity));
        view.setPadding(0, dp(8), 0, dp(8));
        body.addView(view);
        return view;
    }
    private Button button(String text, Runnable click) {
        Button view = new Button(activity);
        view.setAllCaps(false);
        view.setText(text);
        view.setMinHeight(dp(48));
        view.setOnClickListener(v -> click.run());
        body.addView(view);
        return view;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
