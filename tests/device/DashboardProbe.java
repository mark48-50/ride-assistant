package com.example.rideassistant.probe;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.location.Location;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.Map;

public final class DashboardProbe extends Instrumentation {
    private boolean preview;
    private boolean liveAudio;
    private boolean recoverProbe;
    private static final String[] KEYS = {
        "ride_started", "ride_moving_since", "live_speed", "live_fix",
        "dial_max", "buds_mode", "buds_next_mode", "buds_switch_at", "buds_manual_override",
        "status", "adaptive_dial", "ride_history"
    };

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        preview = arguments != null && "true".equals(arguments.getString("preview"));
        liveAudio = arguments != null && "true".equals(arguments.getString("liveAudio"));
        recoverProbe = arguments != null && "true".equals(arguments.getString("recoverProbe"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        Activity activity = null;
        SharedPreferences prefs = getTargetContext().getSharedPreferences("ride_speed", 0);
        if (recoverProbe && prefs.contains("ride_started") && !prefs.contains("ride_moving_wall")
                && prefs.getLong("ride_started", -1) == prefs.getLong("ride_moving_since", -2)
                && prefs.getFloat("live_speed", -1) == 28f && prefs.getInt("dial_max", 0) == 60) {
            prefs.edit().remove("ride_started").remove("ride_moving_since")
                    .remove("live_fix").remove("live_speed").remove("dial_max").commit();
        }
        Map<String, ?> before = prefs.getAll();
        boolean staged = false;
        int code = Activity.RESULT_CANCELED;
        try {
            check(!prefs.contains("ride_started"), "End the active ride before the UI probe.");
            Intent launch = new Intent().setClassName("com.example.rideassistant",
                    "com.example.rideassistant.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity = startActivitySync(launch);
            Object gauge = field(activity, "gauge");
            @SuppressWarnings("unchecked") SparseArray<Button> buttons =
                    (SparseArray<Button>) field(activity, "modeButtons");
            Button next = buttons.get(8);
            Button confirmed = buttons.get(1);
            Button auto = (Button) field(activity, "autoButton");
            Object modes = field(activity, "modes");
            SystemClock.sleep(750);
            boolean connected = next.isEnabled();
            verifyGpsProcessing(activity);
            verifyFuelBar(activity);
            verifyRefillReplay(activity);
            verifySectionOrder(activity);
            verifyDigitMorphAndRefreshRate(activity, gauge);
            verifySweepInterruption(gauge);
            if (liveAudio) {
                verifyLiveAudio(activity);
                verifyFastVolume(activity);
            }
            long now = SystemClock.elapsedRealtime();
            staged = true;
            prefs.edit().putLong("ride_started", now).putLong("ride_moving_since", now)
                    .putBoolean("adaptive_dial", true).putBoolean("buds_manual_override", false)
                    .putInt("buds_mode", 1).putInt("buds_next_mode", 8)
                    .putLong("buds_switch_at", now + 5000).putLong("live_fix", now)
                    .putFloat("live_speed", 54).putInt("dial_max", 90).commit();

            SystemClock.sleep(95);
            float frameSpeed = (float) field(gauge, "displayed");
            check(frameSpeed > 0 && frameSpeed < 54, "Needle skipped its intermediate position.");
            SystemClock.sleep(145);
            TextView volume = (TextView) field(activity, "mediaVolume");
            AudioManager audio = activity.getSystemService(AudioManager.class);
            runOnMainSync(() -> {
                int stream = AudioManager.STREAM_MUSIC;
                int max = audio.getStreamMaxVolume(stream);
                int percent = max > 0 ? Math.round(100f * audio.getStreamVolume(stream) / max) : 0;
                check(volume.getText().toString().equals("Media volume: " + percent + "%"),
                        "Volume display does not match Android's current media step.");
            });
            float beforePulse = (float) field(modes, "pulse");
            SystemClock.sleep(270);
            if (connected) {
                check(confirmed.isSelected() && !next.isSelected(), "Pending mode became selected early.");
                check((int) field(modes, "pending") == 0, "The wrong mode is pulsing.");
                if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    check(beforePulse != (float) field(modes, "pulse"), "The target button did not pulse.");
                }
            } else {
                check(!next.isEnabled() && !confirmed.isEnabled() && !auto.isEnabled()
                        && !confirmed.isSelected() && (int) field(modes, "pending") < 0,
                        "Mode controls were active while the buds were disconnected.");
            }
            SystemClock.sleep(450);
            check(Math.abs((float) field(gauge, "needleScale") - 90) < 0.01f,
                    "The dial did not settle at 90.");
            SystemClock.sleep(1500);
            check((float) field(gauge, "displayed") == 54
                    && !(boolean) field(gauge, "tracking"), "The needle did not hold its position.");

            prefs.edit().putBoolean("buds_manual_override", true)
                    .putLong("live_fix", SystemClock.elapsedRealtime()).commit();
            SystemClock.sleep(250);
            if (connected) {
                check(!auto.isSelected() && confirmed.isSelected(),
                        "Manual override did not preserve the confirmed mode.");
                check((int) field(modes, "pending") < 0, "Pending pulse survived manual override.");
                runOnMainSync(auto::performClick);
                check(!prefs.getBoolean("buds_manual_override", false), "Auto did not clear the override.");
                runOnMainSync(auto::performClick);
                check(prefs.getBoolean("buds_manual_override", false), "Auto did not switch off.");
                runOnMainSync(auto::performClick);
            }

            prefs.edit().putInt("buds_mode", 8).remove("buds_switch_at")
                    .remove("buds_next_mode").putLong("live_fix", SystemClock.elapsedRealtime())
                    .putFloat("live_speed", 28).putInt("dial_max", 60).commit();
            SystemClock.sleep(2600);
            if (connected) {
                check(next.isSelected() && !confirmed.isSelected(), "Confirmed mode did not take selection.");
                check((int) field(modes, "pending") < 0 && (int) field(modes, "selected") == 0,
                        "The selector did not settle on the acknowledged mode.");
            }
            check(Math.abs((float) field(gauge, "needleScale") - 60) < 0.01f,
                    "The dial did not settle at 60.");
            check((float) field(gauge, "displayed") == 28
                    && !(boolean) field(gauge, "tracking"), "The needle did not settle after slowing.");
            if (preview) {
                recordableSequence(prefs);
            } else {
                verifyMusicCard(activity);
                verifyFixedDialAndTrip(activity, prefs, gauge);
            }
            result.putString("stream", "\nDashboard probe passed: smooth speed, steady holds, adaptive/fixed "
                    + "range, section order, GPS processing, earbud selector, media card, volume percentage, and trip details.\n"
                    + (liveAudio ? "Live YMusic volume, automatic stop pause, and silent fast-volume test passed.\n" : ""));
            code = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", "\nDashboard probe FAILED: " + error + "\n");
        } finally {
            if (staged) {
                SharedPreferences.Editor restore = prefs.edit();
                for (String key : KEYS) {
                    Object value = before.get(key);
                    if (value instanceof Long) restore.putLong(key, (Long) value);
                    else if (value instanceof Float) restore.putFloat(key, (Float) value);
                    else if (value instanceof Integer) restore.putInt(key, (Integer) value);
                    else if (value instanceof Boolean) restore.putBoolean(key, (Boolean) value);
                    else if (value instanceof String) restore.putString(key, (String) value);
                    else restore.remove(key);
                }
                restore.commit();
            }
        }
        finish(code, result);
    }

    private void verifySectionOrder(Activity activity) throws Exception {
        View ride = (View) field(activity, "rideButton");
        View music = (View) field(activity, "nowPlaying");
        View buds = (View) field(activity, "modes");
        View gauge = (View) field(activity, "gauge");
        ViewGroup dashboard = (ViewGroup) ride.getParent();
        runOnMainSync(() -> {
            check(dashboard.indexOfChild(music) == dashboard.indexOfChild(ride) + 1
                    && dashboard.indexOfChild(buds) > dashboard.indexOfChild(music),
                    "Now Playing must be immediately below Start ride and above the earbud controls.");
            ViewGroup clockRow = (ViewGroup) dashboard.getChildAt(dashboard.indexOfChild(gauge) + 1);
            check(clockRow.getChildAt(1) instanceof android.widget.TextClock,
                    "The live clock should sit directly below the gauge.");
            try {
                for (String button : new String[]{"previous", "playPause", "next"}) {
                    View action = (View) field(music, button);
                    int minTouchSize = Math.round(48 * activity.getResources().getDisplayMetrics().density);
                    check(action.getWidth() >= minTouchSize && action.getHeight() >= minTouchSize,
                            "Music button is smaller than its 48dp touch target: " + button);
                }
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        });
    }

    private void verifyFuelBar(Activity activity) throws Exception {
        String name = "ride_assistant_fuel_bar_probe";
        SharedPreferences tank = activity.getSharedPreferences(name, 0);
        try {
            tank.edit().clear().putFloat("fuel_capacity_l", 8).putFloat("fuel_remaining_l", 0.5f).commit();
            Class<?> type = Class.forName("com.example.rideassistant.FuelPanel");
            java.lang.reflect.Constructor<?> ctor = type.getDeclaredConstructor(
                    android.content.Context.class, SharedPreferences.class, Runnable.class);
            ctor.setAccessible(true);
            java.lang.reflect.Method refresh = type.getDeclaredMethod("refresh");
            refresh.setAccessible(true);
            runOnMainSync(() -> {
                try {
                    Object panel = ctor.newInstance(activity, tank, (Runnable) () -> {});
                    Object bar = field(panel, "tankBar");
                    TextView remaining = (TextView) field(panel, "range");
                    TextView warning = (TextView) field(panel, "reserve");
                    TextView days = (TextView) field(panel, "days");
                    check("Est. 0.5 / 8 L".contentEquals(remaining.getText())
                            && warning.getText().toString().contains("Refill soon · 27 km remaining"),
                            "The known low level did not show a refill warning.");
                    check("Distance after your first completed ride".contentEquals(days.getText()),
                            "The panel estimated time without any ride history.");
                    check(Math.abs((float) field(bar, "level") - 0.0625f) < 0.0001
                            && (float) field(bar, "reserve") > (float) field(bar, "level"),
                            "The tank bar did not correctly show reserve.");
                    tank.edit().putFloat("fuel_remaining_l", 2).putLong("fuel_refill_at", 1)
                            .putFloat("fuel_since_refill_km", 30).putFloat("fuel_since_refill_l", 0.625f).apply();
                    java.time.ZoneId zone = java.time.ZoneId.systemDefault();
                    java.time.LocalDate day = java.time.LocalDate.now(zone);
                    long today = day.atStartOfDay(zone).toInstant().toEpochMilli();
                    long earlier = day.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli();
                    long outside = day.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli();
                    tank.edit().putString("ride_history", "[{\"end\":" + today + ",\"distance\":15,\"average\":60},"
                            + "{\"end\":" + earlier + ",\"distance\":15,\"average\":60}]").apply();
                    refresh.invoke(panel);
                    check("Est. 6.4 days · Last riding day 15.0 km".contentEquals(days.getText()),
                            "The estimate did not use mileage since refueling and the last riding day.");
                    tank.edit().putString("ride_history", "[{\"end\":" + today + ",\"distance\":15,\"average\":60,\"fuel_l\":0.25},"
                            + "{\"end\":" + earlier + ",\"distance\":15,\"average\":60,\"fuel_l\":0.375},"
                            + "{\"end\":" + outside + ",\"distance\":75,\"average\":60,\"fuel_l\":1}]").apply();
                    refresh.invoke(panel);
                    check("Est. 6.4 days · Last riding day 15.0 km".contentEquals(days.getText()),
                            "Unrelated history changed the tank mileage.");
                    tank.edit().putFloat("fuel_remaining_l", 3).apply();
                    refresh.invoke(panel);
                    check(!warning.getText().toString().contains("Refill soon")
                            && "144 km remaining".contentEquals(warning.getText())
                            && "Est. 9.6 days · Last riding day 15.0 km".contentEquals(days.getText())
                            && (float) field(bar, "level") == 0.375f, "The fuel status did not update after refilling.");
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            });
        } finally {
            activity.deleteSharedPreferences(name);
        }
    }

    private void verifyRefillReplay(Activity activity) throws Exception {
        String name = "ride_assistant_refill_replay_probe";
        SharedPreferences tank = activity.getSharedPreferences(name, 0);
        Class<?> type = Class.forName("com.example.rideassistant.FuelTracking");
        java.lang.reflect.Method restore = type.getDeclaredMethod("restoreLegacyRefill", SharedPreferences.class);
        restore.setAccessible(true);
        java.lang.reflect.Method range = type.getDeclaredMethod("remainingRange", SharedPreferences.class);
        range.setAccessible(true);
        String before = "{\"start\":100,\"distance\":0.1,\"fuel_l\":0.002,\"fuel_cost\":0.222}";
        String after = "{\"start\":200,\"distance\":0.1,\"fuel_l\":0.002,\"fuel_cost\":0.24312,"
                + "\"route\":[[0,0,0,500],[3600,0,0,500],[7200,0,0,500]]}";
        try {
            tank.edit().clear().putFloat("fuel_remaining_l", 4.998f).putFloat("fuel_last_refill_l", 5)
                    .putFloat("fuel_capacity_l", 9).putFloat("fuel_price_per_l", 121.56f)
                    .putString("ride_history", "[" + after + "]").commit();
            restore.invoke(null, tank);
            check(!tank.contains("fuel_refill_at"), "Legacy refill was inferred without a price boundary.");
            tank.edit().putString("ride_history", "[" + before + "," + after + "]").commit();
            restore.invoke(null, tank);
            org.json.JSONArray rides = new org.json.JSONArray(tank.getString("ride_history", "[]"));
            float remaining = tank.getFloat("fuel_remaining_l", 0);
            check(rides.length() == 2 && rides.getJSONObject(0).getDouble("fuel_l") == 0.002
                    && Math.abs(rides.getJSONObject(1).getDouble("fuel_l") - 0.0016) < 0.000001,
                    "The replay did not preserve pre-refill rides and recalculate the post-refill fuel.");
            check(tank.getLong("fuel_refill_at", 0) == 200
                    && Math.abs(tank.getFloat("fuel_since_refill_km", 0) - 0.1) < 0.00001
                    && Math.abs(remaining - 4.9984) < 0.00001
                    && Math.abs((double) range.invoke(null, tank) - remaining * 5 / (0.0016 + 4.9 / 55)) < 0.001,
                    "The existing balance or range was not reconciled.");
            restore.invoke(null, tank);
            check(tank.getFloat("fuel_remaining_l", 0) == remaining, "Fuel was deducted twice on reopening.");
        } finally {
            activity.deleteSharedPreferences(name);
        }
    }

    private void verifySweepInterruption(Object gauge) throws Exception {
        java.lang.reflect.Method sweep = gauge.getClass().getDeclaredMethod("sweep");
        java.lang.reflect.Method fix = gauge.getClass().getDeclaredMethod("setSpeed", float.class, long.class);
        sweep.setAccessible(true);
        fix.setAccessible(true);
        runOnMainSync(() -> {
            try {
                if (!android.animation.ValueAnimator.areAnimatorsEnabled()) return;
                sweep.invoke(gauge);
                android.animation.ValueAnimator animation = (android.animation.ValueAnimator) field(gauge, "startup");
                long now = SystemClock.elapsedRealtime();
                fix.invoke(gauge, 0f, now);
                check(animation.isRunning(), "Stationary GPS cut off the startup sweep.");
                fix.invoke(gauge, 20f, now + 1);
                check(!animation.isRunning() && (boolean) field(gauge, "tracking"),
                        "The moving GPS fix waited behind the startup sweep.");
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            } finally {
                try {
                    fix.invoke(gauge, 0f, -1L);
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            }
        });
    }

    private void verifyDigitMorphAndRefreshRate(Activity activity, Object gauge) throws Exception {
        Object digits = field(gauge, "digits");
        java.lang.reflect.Constructor<?> constructor = digits.getClass().getDeclaredConstructor();
        constructor.setAccessible(true);
        Object sample = constructor.newInstance();
        android.graphics.Canvas canvas = new android.graphics.Canvas(Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888));
        android.graphics.Paint paint = new android.graphics.Paint();
        java.lang.reflect.Method draw = digits.getClass().getDeclaredMethod("draw",
                android.graphics.Canvas.class, android.graphics.Paint.class, int.class, long.class, boolean.class);
        draw.setAccessible(true);
        long now = 1_000_000_000L;
        draw.invoke(sample, canvas, paint, 9, now, true);
        draw.invoke(sample, canvas, paint, 10, now + 100_000_000, true);
        draw.invoke(sample, canvas, paint, 10, now + 128_000_000, true);
        float midway = (float) field(sample, "columns");
        check(midway > 1 && midway < 2, "The second speed digit appeared without morphing.");
        check(!(boolean) draw.invoke(sample, canvas, paint, 10, now + 180_000_000, true)
                && (float) field(sample, "columns") == 2, "The speed digits did not settle.");
        draw.invoke(sample, canvas, paint, 9, now + 200_000_000, false);
        check((float) field(sample, "columns") == 1, "Reduced motion did not skip the digit morph.");
        float requested = activity.getWindow().getAttributes().preferredRefreshRate;
        boolean supports120 = false;
        for (android.view.Display.Mode mode : activity.getWindowManager().getDefaultDisplay().getSupportedModes()) {
            if (Math.abs(mode.getRefreshRate() - 120) < 0.1) supports120 = true;
        }
        check(!supports120 || Math.abs(requested - 120) < 0.1, "The dashboard did not request 120 Hz.");
    }

    private void verifyGpsProcessing(Activity activity) throws Exception {
        String probeFile = "ride_assistant_gps_probe";
        SharedPreferences gps = activity.getSharedPreferences(probeFile, 0);
        long start = SystemClock.elapsedRealtime() - 2700;
        android.location.LocationListener service = gpsService(activity, gps, start);
        gps.edit().clear().putLong("ride_started", start).putBoolean("buds_manual_override", true)
                .putLong("fuel_refill_at", 1)
                .putFloat("fuel_remaining_l", 1f).commit();
        try {
            runOnMainSync(() -> {
                service.onLocationChanged(point(start - 50, 60, 0));
                check(!gps.contains("live_fix"), "GPS fix from before Start ride was counted.");
                Location uncertain = point(start + 50, 60, 0);
                uncertain.setSpeedAccuracyMetersPerSecond(3);
                service.onLocationChanged(uncertain);
                check(!gps.contains("live_fix"), "The service accepted a poor speed fix.");
                service.onLocationChanged(point(start + 100, 2, 0));
                check(!gps.contains("ride_moving_since") && !gps.contains("live_distance"),
                        "The ride started before the bike moved.");
                service.onLocationChanged(point(start + 400, 18, 0));
                service.onLocationChanged(point(start + 1400, 36, 0.0001));
                service.onLocationChanged(point(start + 2400, 72, 0.0002));
                check(gps.getLong("ride_moving_since", -1) == start + 400,
                        "The ride clock did not start at the first moving fix.");
                check(Math.abs(gps.getFloat("live_top", 0) - 72) < 0.01
                        && Math.abs(gps.getFloat("live_average", 0) - 40.5) < 0.01
                        && Math.abs(gps.getFloat("live_distance", 0) - 0.0225) < 0.00001,
                        "Maximum, average, or integrated distance is incorrect.");
                check(Math.abs(gps.getFloat("fuel_remaining_l", 0) - 0.99304534) < 0.00001
                        && Math.abs(gps.getFloat("fuel_since_refill_km", 0) - 0.0225) < 0.00001
                        && Math.abs(gps.getFloat("fuel_since_refill_l", 0) - 0.00695466) < 0.00001,
                        "Fuel remaining did not include the accepted GPS acceleration.");
                ((android.app.Service) service).onDestroy();
            });
            org.json.JSONArray rides = new org.json.JSONArray(gps.getString("ride_history", "[]"));
            check(rides.length() == 1 && !gps.contains("ride_started"), "Ending the ride did not save one record.");
            org.json.JSONObject saved = rides.getJSONObject(0);
            check(saved.getLong("end") > saved.getLong("start") && saved.getLong("duration") >= 2000
                    && saved.getJSONArray("route").length() == 2, "Saved ride times or route points are missing.");
            check(Math.abs(saved.getDouble("top") - 72) < 0.01
                    && Math.abs(saved.getDouble("average") - 40.5) < 0.01
                    && Math.abs(saved.getDouble("distance") - 0.0225) < 0.00001,
                    "Ride totals changed when saved.");
            check(Math.abs(saved.getDouble("fuel_l") - 0.00695466) < 0.00001
                    && Math.abs(saved.getDouble("fuel_cost") - 0.77196725) < 0.00001,
                    "Trip history did not save petrol estimates.");
            java.lang.reflect.Method refill = Class.forName("com.example.rideassistant.FuelTracking")
                    .getDeclaredMethod("logRefill", SharedPreferences.class, double.class,
                            double.class, double.class, double.class);
            refill.setAccessible(true);
            gps.edit().clear().commit();
            refill.invoke(null, gps, 500.0 / 111, 111d, 30d, -1d);
            check(!gps.contains("fuel_remaining_l"), "An unknown starting level became a known range.");
            refill.invoke(null, gps, 2d, 111d, 30d, 0.5d);
            refill.invoke(null, gps, 3d, 112d, 25d, -1d);
            check(gps.getFloat("fuel_remaining_l", 0) == 5.5f && gps.getFloat("fuel_since_refill_km", -1) == 0
                    && gps.getFloat("fuel_since_refill_l", -1) == 0 && gps.getFloat("fuel_price_per_l", 0) == 112f
                    && gps.getFloat("fuel_reminder_km", 0) == 25f, "Refill or reminder settings were not saved.");
            org.json.JSONArray route = new org.json.JSONArray("[[0,100,100,170],[2000,110,110,230],"
                    + "[9000,140,140,250],[11000,150,150,570],[13000,160,160,600]]");
            Class<?> view = Class.forName("com.example.rideassistant.RideRouteView");
            java.lang.reflect.Constructor<?> constructor = view.getDeclaredConstructor(
                    android.content.Context.class, org.json.JSONArray.class, double.class);
            constructor.setAccessible(true);
            java.lang.reflect.Method slow = view.getDeclaredMethod("belowAverageMillis");
            slow.setAccessible(true);
            check((long) slow.invoke(constructor.newInstance(activity, route, 40d)) == 2000,
                    "Below-average time included a GPS gap or an above-average segment.");
        } finally {
            activity.deleteSharedPreferences(probeFile);
        }
    }

    private static android.location.LocationListener gpsService(Activity activity,
            SharedPreferences gps, long start) throws Exception {
        Class<?> type = Class.forName("com.example.rideassistant.SpeedService");
        android.location.LocationListener service =
                (android.location.LocationListener) type.getConstructor().newInstance();
        java.lang.reflect.Method attach = android.content.ContextWrapper.class.getDeclaredMethod(
                "attachBaseContext", android.content.Context.class);
        attach.setAccessible(true);
        attach.invoke(service, activity.getApplicationContext());
        setField(service, "stats", gps);
        setField(service, "audio", activity.getSystemService(AudioManager.class));
        setField(service, "armedAt", start);
        return service;
    }

    private void verifyLiveAudio(Activity activity) throws Exception {
        MediaSessionManager manager = activity.getSystemService(MediaSessionManager.class);
        ComponentName access = new ComponentName(activity.getPackageName(),
                "com.example.rideassistant.MusicAccessService");
        MediaController player = null;
        for (MediaController session : manager.getActiveSessions(access)) {
            if ("com.kapp.youtube.final".equals(session.getPackageName())) {
                player = session;
                break;
            }
        }
        check(player != null && player.getPlaybackState() != null
                && player.getPlaybackState().getState() == PlaybackState.STATE_PAUSED,
                "Start this optional test with a paused YMusic track.");
        AudioManager audio = activity.getSystemService(AudioManager.class);
        int stream = AudioManager.STREAM_MUSIC;
        int oldVolume = audio.getStreamVolume(stream);
        long start = SystemClock.elapsedRealtime();
        String probeFile = "ride_assistant_audio_probe";
        SharedPreferences gps = activity.getSharedPreferences(probeFile, 0);
        android.location.LocationListener service = gpsService(activity, gps, start);
        gps.edit().clear().putLong("ride_started", start).putBoolean("buds_manual_override", true).commit();
        try {
            player.getTransportControls().play();
            for (int step = 0; step < 15 && !audio.isMusicActive(); step++) SystemClock.sleep(200);
            check(audio.isMusicActive(), "YMusic could not start playback.");
            runOnMainSync(() -> service.onLocationChanged(point(SystemClock.elapsedRealtime(), 20, 0)));
            waitForVolume(audio, Math.round(audio.getStreamMaxVolume(stream) * 0.35f));
            check(audio.getStreamVolume(stream) == Math.round(audio.getStreamMaxVolume(stream) * 0.35f),
                    "The 20 km/h reading did not set the 35% volume target.");
            awaitStoppedReadings(service);
            for (int step = 0; step < 10 && player.getPlaybackState().getState() != PlaybackState.STATE_PAUSED; step++) {
                SystemClock.sleep(200);
            }
            check(player.getPlaybackState().getState() == PlaybackState.STATE_PAUSED,
                    "Five seconds stopped did not pause live YMusic.");
            runOnMainSync(() -> service.onLocationChanged(point(SystemClock.elapsedRealtime(), 15, 0)));
            for (int step = 0; step < 15 && player.getPlaybackState().getState() != PlaybackState.STATE_PLAYING; step++) {
                SystemClock.sleep(150);
            }
            check(player.getPlaybackState().getState() == PlaybackState.STATE_PLAYING,
                    "Movement within one minute did not resume the auto-paused track.");
            waitForVolume(audio, Math.round(audio.getStreamMaxVolume(stream) * 0.35f));
        } finally {
            player.getTransportControls().pause();
            audio.setStreamVolume(stream, oldVolume, 0);
            activity.deleteSharedPreferences(probeFile);
        }
    }

    private void awaitStoppedReadings(android.location.LocationListener service) {
        SystemClock.sleep(200);
        for (int sample = 0; sample <= 5; sample++) {
            if (sample > 0) SystemClock.sleep(1010);
            runOnMainSync(() -> service.onLocationChanged(point(SystemClock.elapsedRealtime(), 0, 0)));
        }
    }

    private void verifyFastVolume(Activity activity) throws Exception {
        AudioManager audio = activity.getSystemService(AudioManager.class);
        int stream = AudioManager.STREAM_MUSIC;
        int oldVolume = audio.getStreamVolume(stream);
        int sampleRate = 16000;
        short[] silence = new short[sampleRate];
        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(2 * silence.length).build();
        String probeFile = "ride_assistant_fast_probe";
        SharedPreferences gps = activity.getSharedPreferences(probeFile, 0);
        try {
            check(track.write(silence, 0, silence.length) == silence.length, "Silent audio could not be queued.");
            track.setLoopPoints(0, silence.length, -1);
            track.setVolume(0);
            track.play();
            for (int step = 0; step < 10 && !audio.isMusicActive(); step++) SystemClock.sleep(100);
            check(audio.isMusicActive(), "Android did not register the silent media stream.");
            long start = SystemClock.elapsedRealtime();
            android.location.LocationListener service = gpsService(activity, gps, start);
            gps.edit().clear().putLong("ride_started", start).putBoolean("buds_manual_override", true).commit();
            runOnMainSync(() -> service.onLocationChanged(point(SystemClock.elapsedRealtime(), 50, 0)));
            check(audio.getStreamVolume(stream) == oldVolume, "50 km/h triggered a volume change.");
            SystemClock.sleep(200);
            for (int sample = 0; sample <= 5; sample++) {
                if (sample > 0) SystemClock.sleep(1010);
                runOnMainSync(() -> service.onLocationChanged(point(SystemClock.elapsedRealtime(), 51, 0)));
                if (sample < 5) check(audio.getStreamVolume(stream) == oldVolume, "Fast volume rose before five seconds.");
            }
            if (Math.abs(Math.round(audio.getStreamMaxVolume(stream) * 0.8f) - oldVolume) > 1) {
                check(audio.getStreamVolume(stream) != Math.round(audio.getStreamMaxVolume(stream) * 0.8f),
                        "Fast volume jumped directly to the target.");
            }
            waitForVolume(audio, Math.round(audio.getStreamMaxVolume(stream) * 0.8f));
            check(audio.getStreamVolume(stream) == Math.round(audio.getStreamMaxVolume(stream) * 0.8f),
                    "Five seconds above 50 km/h did not set the 80% volume target.");
        } finally {
            audio.setStreamVolume(stream, oldVolume, 0);
            track.release();
            activity.deleteSharedPreferences(probeFile);
        }
    }

    private static void waitForVolume(AudioManager audio, int volume) {
        for (int count = 0; count < 40 && audio.getStreamVolume(AudioManager.STREAM_MUSIC) != volume; count++) {
            SystemClock.sleep(100);
        }
    }

    private static Location point(long elapsed, double kmh, double coordinateOffset) {
        Location fix = new Location("gps");
        fix.setElapsedRealtimeNanos(elapsed * 1000000);
        fix.setAccuracy(5);
        fix.setLatitude(10 + coordinateOffset);
        fix.setLongitude(20 + coordinateOffset);
        fix.setSpeed((float) (kmh / 3.6));
        return fix;
    }

    private void verifyMusicCard(Activity activity) throws Exception {
        Object card = field(activity, "nowPlaying");
        TextView title = (TextView) field(card, "title");
        TextView artist = (TextView) field(card, "artist");
        ImageView artwork = (ImageView) field(card, "artwork");
        ImageButton toggle = (ImageButton) field(card, "playPause");
        ImageButton next = (ImageButton) field(card, "next");
        ImageButton previous = (ImageButton) field(card, "previous");
        Bitmap cover = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        cover.eraseColor(0xff30f2e4);
        MediaSession session = new MediaSession(activity, "Ride Assistant playback test");
        try {
            session.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { session.setPlaybackState(testPlayback(true)); }
                @Override public void onPause() { session.setPlaybackState(testPlayback(false)); }
                @Override public void onSkipToNext() { session.setMetadata(testTrack("Second track", cover)); }
                @Override public void onSkipToPrevious() { session.setMetadata(testTrack("First track", cover)); }
            }, new android.os.Handler(android.os.Looper.getMainLooper()));
            session.setMetadata(testTrack("First track", cover));
            session.setPlaybackState(testPlayback(true));
            java.lang.reflect.Method bind = card.getClass().getDeclaredMethod("bind", MediaController.class);
            bind.setAccessible(true);
            runOnMainSync(() -> {
                try {
                    bind.invoke(card, new MediaController(activity, session.getSessionToken()));
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
                check("First track".contentEquals(title.getText())
                        && "Test artist".contentEquals(artist.getText())
                        && artwork.getDrawable() != null, "Track details or artwork missing.");
                check(toggle.isEnabled() && next.isEnabled() && previous.isEnabled(), "Playback controls unavailable.");
                check("Pause".contentEquals(toggle.getContentDescription()), "Playing state was not shown.");
                toggle.performClick();
            });
            SystemClock.sleep(300);
            runOnMainSync(() -> {
                check("Play".contentEquals(toggle.getContentDescription()), "Pause did not update the control.");
                toggle.performClick();
                next.performClick();
            });
            SystemClock.sleep(300);
            runOnMainSync(() -> {
                check("Pause".contentEquals(toggle.getContentDescription()), "Play did not resume media.");
                check("Second track".contentEquals(title.getText()), "Next track details did not load.");
                previous.performClick();
            });
            SystemClock.sleep(300);
            runOnMainSync(() ->
                check("First track".contentEquals(title.getText()), "Previous track details did not load."));
            verifyRideNotification(activity, session);
        } finally {
            session.release();
        }
    }

    private void verifyRideNotification(Activity activity, MediaSession session) throws Exception {
        String stateFile = "ride_notification_probe";
        SharedPreferences stats = activity.getSharedPreferences(stateFile, 0);
        long now = SystemClock.elapsedRealtime();
        stats.edit().putLong("live_fix", now).putLong("ride_moving_wall", System.currentTimeMillis() - 60000)
                .putFloat("live_speed", 42).putFloat("live_distance", 0.75f)
                .putFloat("fuel_remaining_l", 1).putFloat("live_average", 40).putFloat("live_top", 45).commit();
        try {
            Class<?> type = Class.forName("com.example.rideassistant.RideNotification");
            java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(
                    android.content.Context.class, long.class, SharedPreferences.class, AudioManager.class);
            constructor.setAccessible(true);
            Object liveNotice = constructor.newInstance(activity, now - 60000, stats,
                    activity.getSystemService(AudioManager.class));
            java.lang.reflect.Method build = type.getDeclaredMethod("build", MediaController.class);
            build.setAccessible(true);
            MediaController player = new MediaController(activity, session.getSessionToken());
            android.app.Notification notification = (android.app.Notification) build.invoke(liveNotice, player);
            String heading = notification.extras.getString(android.app.Notification.EXTRA_TITLE);
            check("Ride · 42 km/h".equals(heading) && notification.contentView != null
                    && notification.bigContentView != null
                    && notification.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER),
                    "The ride notification is missing its layouts or timer.");
            android.app.NotificationManager notifications =
                    activity.getSystemService(android.app.NotificationManager.class);
            check(notifications.getNotificationChannel(notification.getChannelId()).getImportance()
                    == android.app.NotificationManager.IMPORTANCE_HIGH, "The ride notification channel is not high priority.");
            android.widget.RemoteViews expanded = notification.bigContentView;
            String playerName = activity.getApplicationInfo().loadLabel(activity.getPackageManager()).toString();
            java.util.concurrent.atomic.AtomicReference<Throwable> renderingFailure =
                    new java.util.concurrent.atomic.AtomicReference<>();
            runOnMainSync(() -> {
                try {
                    View preview = expanded.apply(activity, new android.widget.FrameLayout(activity));
                    int speedId = activity.getResources().getIdentifier("ride_expanded_speed", "id", activity.getPackageName());
                    TextView speed = preview.findViewById(speedId);
                    check(speed != null && "42".contentEquals(speed.getText())
                            && speed.getTextSize() >= 44 * activity.getResources().getDisplayMetrics().scaledDensity,
                            "The expanded notification speed is missing or too small.");
                    check(hasLabel(preview, "0.75 km · Fuel 55 km left")
                                    && hasLabel(preview, playerName + " · First track · Test artist"),
                            "The expanded view is missing ride or track details.");
                } catch (RuntimeException | AssertionError error) {
                    renderingFailure.set(error);
                }
            });
            if (renderingFailure.get() != null) throw new AssertionError("Notification preview failed", renderingFailure.get());
            Class<?> players = Class.forName("com.example.rideassistant.MusicPlayer");
            java.lang.reflect.Method current = players.getDeclaredMethod("current", java.util.List.class, String.class);
            current.setAccessible(true);
            java.util.List<MediaController> onePlayer = java.util.Collections.singletonList(player);
            check(current.invoke(null, onePlayer, "") == player
                    && current.invoke(null, onePlayer, activity.getPackageName()) == player
                    && current.invoke(null, onePlayer, "com.spotify.music") == null,
                    "The player selector ignored the chosen package or its automatic mode.");
            check(notification.actions.length == 3 && "Pause".contentEquals(notification.actions[1].title),
                    "The playing notification is missing playback controls.");
            java.lang.reflect.Method control = type.getDeclaredMethod("control", MediaController.class, String.class);
            control.setAccessible(true);
            control.invoke(null, player, "com.example.rideassistant.PAUSE");
            SystemClock.sleep(300);
            check(player.getPlaybackState().getState() == PlaybackState.STATE_PAUSED,
                    "The notification pause command did not reach the media session.");
            notification = (android.app.Notification) build.invoke(liveNotice, player);
            check("Play".contentEquals(notification.actions[1].title), "The notification did not update after pause.");
            control.invoke(null, player, "com.example.rideassistant.NEXT");
            SystemClock.sleep(300);
            check("Second track".contentEquals(player.getMetadata().getDescription().getTitle()),
                    "The notification next command did not reach the selected player.");
        } finally {
            activity.deleteSharedPreferences(stateFile);
        }
    }

    private static MediaMetadata testTrack(String title, Bitmap cover) {
        return new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Test artist")
                .putBitmap(MediaMetadata.METADATA_KEY_ART, cover).build();
    }

    private static PlaybackState testPlayback(boolean playing) {
        return new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0,
                        playing ? 1 : 0).build();
    }

    private void verifyFixedDialAndTrip(Activity activity, SharedPreferences prefs, Object gauge)
            throws Exception {
        Button dial = (Button) field(activity, "dialScaleButton");
        runOnMainSync(dial::performClick);
        SystemClock.sleep(1250);
        check(!prefs.getBoolean("adaptive_dial", true)
                && Math.abs((float) field(gauge, "needleScale") - 120) < 0.01f,
                "Fixed dial did not stay at 120 during a low-speed fix.");

        Button rideButton = (Button) field(activity, "rideButton");
        org.json.JSONArray rides = new org.json.JSONArray(prefs.getString("ride_history", "[]"));
        long end = System.currentTimeMillis();
        rides.put(new org.json.JSONObject().put("start", end - 120000).put("end", end)
                .put("duration", 120000).put("distance", 1.23).put("average", 36.9).put("top", 57.0)
                .put("fuel_l", 0.88).put("fuel_cost", 97.68)
                .put("route", new org.json.JSONArray("[[0,100,100,111],[2000,120,120,370]]")));
        runOnMainSync(rideButton::performClick);
        prefs.edit().remove("ride_started").putString("ride_history", rides.toString()).commit();
        SystemClock.sleep(1100);
        android.app.Dialog dialog = (android.app.Dialog) field(activity, "tripDialog");
        check(dialog != null && dialog.isShowing(), "Completed trip did not open.");
        runOnMainSync(() -> {
            android.view.View root = dialog.getWindow().getDecorView();
            check(hasLabel(root, "Ride " + rides.length()) && hasLabel(root, "1.23 km")
                    && hasLabel(root, "Trip endpoints") && hasLabel(root, "GPS route"),
                    "Completed trip is missing its distance, endpoint details, or route.");
            check(hasLabel(root, "Petrol used") && hasLabel(root, "0.88 L") && hasLabel(root, "₹97.68"),
                    "The trip view did not show petrol and cost estimates.");
            dialog.dismiss();
        });
        ViewGroup history = (ViewGroup) field(activity, "historyList");
        runOnMainSync(() -> {
            ViewGroup newest = (ViewGroup) history.getChildAt(0);
            View eye = newest.getChildAt(1);
            check(hasLabel(newest, "Ride " + rides.length())
                    && ("View ride " + rides.length() + " details").contentEquals(eye.getContentDescription()),
                    "The newest numbered ride is missing its details button.");
            eye.performClick();
        });
        android.app.Dialog fromHistory = (android.app.Dialog) field(activity, "tripDialog");
        check(fromHistory != null && fromHistory.isShowing()
                && hasLabel(fromHistory.getWindow().getDecorView(), "Ride " + rides.length()),
                "The eye button did not open the selected ride.");
        runOnMainSync(fromHistory::dismiss);
    }

    private static boolean hasLabel(android.view.View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup children = (android.view.ViewGroup) view;
            for (int i = 0; i < children.getChildCount(); i++) {
                if (hasLabel(children.getChildAt(i), text)) return true;
            }
        }
        return false;
    }

    private static void recordableSequence(SharedPreferences prefs) {
        prefs.edit().putInt("buds_mode", 1).remove("buds_next_mode")
                .remove("buds_switch_at").commit();
        showSpeed(prefs, 0, false);
        SystemClock.sleep(1300);
        for (int speed : new int[]{13, 26, 37, 46}) {
            showSpeed(prefs, speed, false);
            SystemClock.sleep(850);
        }
        long now = SystemClock.elapsedRealtime();
        prefs.edit().putInt("buds_next_mode", 8).putLong("buds_switch_at", now + 5000).commit();
        for (int speed : new int[]{52, 55, 58, 60, 61, 57}) {
            showSpeed(prefs, speed, speed >= 60 || speed == 57);
            SystemClock.sleep(850);
        }
        prefs.edit().putInt("buds_mode", 8).remove("buds_next_mode")
                .remove("buds_switch_at").commit();
        showSpeed(prefs, 41, true);
        SystemClock.sleep(850);
        showSpeed(prefs, 28, false);
        SystemClock.sleep(1050);
        showSpeed(prefs, 0, false);
        SystemClock.sleep(1150);
    }

    private static void showSpeed(SharedPreferences prefs, int speed, boolean expanded) {
        prefs.edit().putFloat("live_speed", speed).putInt("dial_max", expanded ? 90 : 60)
                .putLong("live_fix", SystemClock.elapsedRealtime()).commit();
    }

    private static Object field(Object object, String name) throws ReflectiveOperationException {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static void setField(Object object, String name, Object value) throws ReflectiveOperationException {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
