package com.example.rideassistant;

import android.app.*;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.*;
import android.media.AudioManager;
import android.os.*;

public final class SpeedService extends Service implements LocationListener {
    private static boolean sessionRunning;
    static final GpsMode.Meter GPS_METER = new GpsMode.Meter();

    static boolean hasRunningSession() { return sessionRunning; }
    private final SpeedPolicy policy = new SpeedPolicy();
    private final DialRange dialRange = new DialRange();
    private final org.json.JSONArray route = new org.json.JSONArray();
    private long lastRoutePoint = -1;
    private LocationManager gps;
    private AudioManager audio;
    private RideAudio rideAudio;
    private RideNotification rideNotification;
    private SharedPreferences stats;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long lastFix, lastAttempt, observedMs, movingSince;
    private long rideStartClock;
    private long timerPausedAt, timerPausedTotal;
    private long armedAt;
    private double sum, previousSpeed, top;
    private double distanceKm, fuelUsed;
    private SpeedPolicy.Band applied;
    private SpeedPolicy.Band volumeApplied;
    private boolean busy, started, destroyed;
    private boolean pauseSent;
    private final Runnable refreshNotification = new Runnable() {
        @Override public void run() {
            if (rideNotification.visible()) rideNotification.update(rideAudio.currentPlayer());
            main.postDelayed(this, 1000);
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (!SecurityGate.allowed(this)) { stopSelf(id); return START_NOT_STICKY; }
        String action = intent == null ? null : intent.getAction();
        if (action != null) {
            if (!started) {
                stopSelf(id);
            } else if (intent.getLongExtra(RideNotification.RIDE_ID, -1) == armedAt
                    && T200Controller.hasHeadphoneOutput(this)) {
                rideAudio.clearPause();
                RideNotification.control(rideAudio.currentPlayer(), action);
            }
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        started = true;
        sessionRunning = true;
        stats = SecurePrefs.ride(this);
        armedAt = SystemClock.elapsedRealtime();
        GPS_METER.reset();
        stats.edit().putLong("ride_started", armedAt)
                .remove("ride_moving_since")
                .remove("ride_moving_wall")
                .remove(RideHistory.PAUSED_AT).remove(RideHistory.PAUSED_TOTAL)
                .remove("dial_expanded").remove(DialRange.KEY).remove(RideAudio.RESUME_UNTIL)
                .remove("buds_switch_at").remove("buds_next_mode")
                .remove("live_fix").remove("live_speed").remove("live_top")
                .remove("live_fuel_l").putInt("live_fuel_model", FuelTracking.FUEL_MODEL)
                .putFloat("live_fuel_price",
                        stats.getFloat(FuelTracking.PRICE, FuelEstimate.DEFAULT_PRICE))
                .remove("live_average").remove("live_distance").apply();
        if (!stats.contains("last_top") && stats.contains("top")) {
            stats.edit().putFloat("last_top", stats.getFloat("top", 0))
                    .putFloat("last_average", stats.getFloat("average", 0)).apply();
        }
        audio = getSystemService(AudioManager.class);
        gps = getSystemService(LocationManager.class);
        rideAudio = new RideAudio(this, audio, main, stats);
        rideNotification = new RideNotification(this, armedAt, stats, audio);
        startForeground(RideNotification.ID, rideNotification.build(null));
        main.post(refreshNotification);
        try {
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, GpsMode.interval(GpsMode.selected(stats)), 0, this,
                    Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException error) {
            stats.edit().putString("status", "GPS unavailable").apply();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override public void onLocationChanged(Location fix) {
        long now = fix.getElapsedRealtimeNanos() / 1000000L;
        boolean usable = fix.hasSpeed() && (!fix.hasSpeedAccuracy() || fix.getSpeedAccuracyMetersPerSecond() <= 2)
                && now >= armedAt && SystemClock.elapsedRealtime() - now <= 3000 && now > lastFix;
        GPS_METER.add(fix, usable);
        if (!usable) return;
        double speed = Math.round(fix.getSpeed() * 3600.0) / 1000.0;
        SharedPreferences.Editor update = stats.edit().putLong("live_fix", now)
                .putFloat("live_speed", (float) speed);
        boolean contiguous = lastFix != 0 && now - lastFix <= 5000;
        boolean continuousDial = contiguous && now - lastFix <= 2000;
        if (!contiguous) policy.resetCandidate();
        if (movingSince == 0 && speed > 2) {
            movingSince = now;
            rideStartClock = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - now);
            update.putLong("ride_moving_since", movingSince).putLong("ride_moving_wall", rideStartClock);
        }
        if (movingSince != 0 && lastFix >= movingSince && contiguous) {
            long interval = now - lastFix;
            double segmentSpeed = (previousSpeed + speed) / 2;
            double segmentSpeedMillis = segmentSpeed * interval;
            sum += segmentSpeedMillis;
            distanceKm = sum / 3600000;
            observedMs += interval;
            double consumed = FuelEstimate.segmentLitres(previousSpeed, speed, interval,
                    FuelTracking.economy(stats), FuelTracking.fast(stats));
            fuelUsed += consumed;
            MileageTest.record(stats, update, previousSpeed, speed, interval, segmentSpeedMillis / 3600000);
            FuelTracking.recordSegment(stats, update, segmentSpeedMillis / 3600000, consumed);
        }
        previousSpeed = speed;
        lastFix = now;
        if (movingSince != 0) {
            if (fix.hasAccuracy() && fix.getAccuracy() <= 30
                    && (lastRoutePoint < 0 || now - lastRoutePoint >= 2000)) {
                route.put(new org.json.JSONArray().put(now - movingSince)
                        .put(Math.round(fix.getLatitude() * 100000))
                        .put(Math.round(fix.getLongitude() * 100000))
                        .put(Math.round(speed * 10)));
                lastRoutePoint = now;
            }
            top = Math.max(top, speed);
            update.putFloat("live_top", (float) top).putFloat("live_distance", (float) distanceKm)
                    .putFloat("live_fuel_l", (float) fuelUsed)
                    .putFloat("live_average", observedMs > 0 ? (float) (sum / observedMs) : 0)
                    .putInt(DialRange.KEY, dialRange.update(speed, now, continuousDial));
        }
        SpeedPolicy.Band target = policy.update(speed, now);
        if (timerPausedAt != 0 && speed > 2) {
            timerPausedTotal += now - timerPausedAt;
            timerPausedAt = 0;
            update.remove(RideHistory.PAUSED_AT).putLong(RideHistory.PAUSED_TOTAL, timerPausedTotal);
        } else if (timerPausedAt == 0 && movingSince != 0 && target == SpeedPolicy.Band.STOPPED
                && policy.canApply(target)) {
            timerPausedAt = now;
            update.putLong(RideHistory.PAUSED_AT, timerPausedAt);
        }
        SpeedPolicy.Band pending = policy.pendingBand(now);
        boolean autoBuds = !stats.getBoolean("buds_manual_override", false);
        boolean budsConnected = T200Controller.isConnected(this);
        if (!budsConnected) applied = null;
        if (budsConnected && autoBuds && pending != null && stats.getInt("buds_mode", 0) != pending.mode) {
            update.putInt("buds_next_mode", pending.mode).putLong("buds_switch_at", policy.switchAt(now));
        } else {
            update.remove("buds_next_mode").remove("buds_switch_at");
        }
        update.apply();
        if (started && movingSince != 0 && stats.contains(FuelTracking.REMAINING)) FuelTracking.checkReminder(this, stats);
        if (rideAudio == null) rideAudio = new RideAudio(this, audio, main, stats);
        if (speed > 2) pauseSent = false;
        rideAudio.onSpeed(speed, now);
        boolean headphones = T200Controller.hasHeadphoneOutput(this);
        if (!headphones) rideAudio.headphonesDisconnected();
        boolean musicActive = headphones && audio.isMusicActive();
        if (!musicActive) {
            volumeApplied = null;
            rideAudio.musicInactive();
        }
        if (target == null || !policy.canApply(target)) return;
        if (target == SpeedPolicy.Band.STOPPED && movingSince != 0 && !pauseSent && musicActive) {
            pauseSent = true;
            rideAudio.pauseAtStop();
        }
        if (target == SpeedPolicy.Band.STOPPED) {
            volumeApplied = null;
        } else if (musicActive && target != volumeApplied) {
            rideAudio.applyPercent(target.volume);
            volumeApplied = target;
        }
        if (!autoBuds || !budsConnected) {
            applied = null;
            return;
        }
        if (target == applied && stats.getInt("buds_mode", 0) == target.mode) return;
        if (busy || now - lastAttempt < 5000) return;
        busy = true;
        lastAttempt = now;
        T200Controller.setPairedMode(this, target.mode,
                () -> stats.getLong("ride_started", -1) == armedAt
                        && !stats.getBoolean("buds_manual_override", false), message -> main.post(() -> {
            busy = false;
            if (destroyed || stats.getBoolean("buds_manual_override", false)) return;
            if (!message.equals(T200Controller.ACKNOWLEDGED)) {
                stats.edit().putString("status", message).apply();
                return;
            }
            applied = target;
            stats.edit().remove("status").apply();
        }));
    }

    @Override public void onDestroy() {
        destroyed = true;
        // Ending a ride from any screen must also end its active navigation.
        if (NavigationService.active != null) stopService(new Intent(this, NavigationService.class));
        main.removeCallbacks(refreshNotification);
        if (rideNotification != null) stopForeground(STOP_FOREGROUND_REMOVE);
        if (rideAudio != null) rideAudio.close();
        if (gps != null) gps.removeUpdates(this);
        if (stats != null) {
            SharedPreferences.Editor saved = stats.edit().remove("ride_started").remove("buds_manual_override")
                    .remove("ride_moving_since").remove("ride_moving_wall").remove("live_fix").remove("live_speed")
                    .remove("buds_switch_at").remove("buds_next_mode")
                    .remove(DialRange.KEY).remove(RideAudio.RESUME_UNTIL)
                    .remove(RideHistory.PAUSED_AT).remove(RideHistory.PAUSED_TOTAL);
            if (movingSince != 0) {
                long duration = RideHistory.duration(movingSince, timerPausedAt, timerPausedTotal, SystemClock.elapsedRealtime());
                float average = observedMs > 0 ? (float) (sum / observedMs) : 0;
                saved.putFloat("last_top", (float) top).putLong("last_duration", duration)
                        .putFloat("last_average", average).putFloat("last_distance", (float) distanceKm);
                RideHistory.append(stats, saved, rideStartClock, System.currentTimeMillis(),
                        duration, distanceKm, average, top, route, fuelUsed,
                        stats.getFloat("live_fuel_price", FuelEstimate.DEFAULT_PRICE));
            }
            saved.apply();
        }
        sessionRunning = false;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
