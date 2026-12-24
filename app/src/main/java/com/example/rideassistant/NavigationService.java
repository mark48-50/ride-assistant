package com.example.rideassistant;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import android.speech.tts.TextToSpeech;
import java.util.Locale;

public final class NavigationService extends Service implements LocationListener {
    private static final int NOTIFICATION = 7703;
    private static final String CHANNEL = "ride_navigation";
    private static NavigationRoute pending;
    static NavigationService active;
    NavigationRoute route;
    Location fix;
    boolean rerouting, arrived, muted, retry;
    double progress, nextMetres;
    NavigationRoute.Step next;
    private int offCount, spokenIndex = -1;
    private long lastRequest, lastFix;
    private LocationManager gps;
    private TextToSpeech voice;
    private boolean voiceReady;
    private final Handler main = new Handler(Looper.getMainLooper());

    static void begin(Context context, NavigationRoute route) {
        pending = route;
        try { context.startForegroundService(new Intent(context, NavigationService.class)); }
        catch (RuntimeException unavailable) { pending = null; throw unavailable; }
    }

    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (!SecurityGate.allowed(this)) { stopSelf(id); return START_NOT_STICKY; }
        if (intent != null && "end".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (pending == null) {
            if (active == null) stopSelf();
            return START_NOT_STICKY;
        }
        route = pending;
        pending = null;
        active = this;
        progress = 0;
        chooseStep();
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Navigation", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, notification());
        gps = getSystemService(LocationManager.class);
        try {
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException error) {
            stopSelf();
            return START_NOT_STICKY;
        }
        voice = new TextToSpeech(this, status -> {
            if (active == this && status == TextToSpeech.SUCCESS && voice != null) {
                voice.setAudioAttributes(new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
                voiceReady = true;
            }
        });
        return START_NOT_STICKY;
    }

    @Override public void onLocationChanged(Location location) {
        long ms = location.getElapsedRealtimeNanos() / 1000000;
        if (arrived || ms <= lastFix || SystemClock.elapsedRealtime() - ms > 4000
                || !location.hasAccuracy() || location.getAccuracy() > 50) return;
        lastFix = ms;
        fix = location;
        NavigationRoute.Point p = new NavigationRoute.Point(location.getLatitude(), location.getLongitude());
        double best = Double.POSITIVE_INFINITY, bestProgress = progress;
        double latScale = 111195, lonScale = latScale * Math.cos(Math.toRadians(p.lat));
        for (int i = 1; i < route.points.size(); i++) {
            NavigationRoute.Point a = route.points.get(i - 1), b = route.points.get(i);
            double x = (a.lon - p.lon) * lonScale, y = (a.lat - p.lat) * latScale;
            double dx = (b.lon - a.lon) * lonScale, dy = (b.lat - a.lat) * latScale;
            double square = dx * dx + dy * dy;
            if (square == 0) continue;
            double fraction = Math.max(0, Math.min(1, -(x * dx + y * dy) / square));
            double distance = Math.hypot(x + fraction * dx, y + fraction * dy);
            double along = route.metres[i - 1] + fraction * (route.metres[i] - route.metres[i - 1]);
            if (along < progress - 80) continue;
            double score = distance + Math.min(35, Math.abs(along - progress) * .025);
            if (score < best) {
                best = score;
                bestProgress = along;
            }
        }
        if (best > Math.max(38, location.getAccuracy() * 1.8)) {
            offCount++;
            if (!rerouting && offCount >= 3 && ms - lastRequest > 12000) requestRoute(p, ms);
        } else {
            offCount = 0;
            retry = false;
            progress = Math.max(progress, bestProgress);
            if (route.length() - progress < 55 && NavigationRoute.distance(p, route.destination.point) < 35) {
                arrived = true;
                say("You have arrived.");
                gps.removeUpdates(this);
            }
            chooseStep();
            if (!arrived && next != null && nextMetres <= 100 && spokenIndex != next.index) {
                spokenIndex = next.index;
                say(nextMetres > 20 ? "In " + Math.round(nextMetres / 10) * 10 + " metres, " + next.voice : next.voice);
            }
        }
        if (lastNotification == 0 || ms - lastNotification >= 1500 || arrived) {
            lastNotification = ms;
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification());
        }
    }

    private long lastNotification;
    private void chooseStep() {
        next = null;
        nextMetres = Math.max(0, route.length() - progress);
        for (NavigationRoute.Step candidate : route.steps) {
            double metre = route.metres[candidate.index];
            if (candidate.index > 0 && metre >= progress - 8) {
                next = candidate;
                nextMetres = Math.max(0, metre - progress);
                break;
            }
        }
    }
    private void requestRoute(NavigationRoute.Point point, long time) {
        lastRequest = time;
        rerouting = true;
        NavigationRoute.Destination destination = route.destination;
        NavigationRoute.IO.execute(() -> {
            NavigationRoute updated = null;
            try { updated = NavigationRoute.fetch(point, destination); }
            catch (Exception unavailable) { android.util.Log.w("RideNavigation", "Reroute unavailable", unavailable); }
            NavigationRoute result = updated;
            main.post(() -> {
                if (active != this || arrived) return;
                rerouting = false;
                retry = result == null;
                if (result != null) {
                    route = result;
                    progress = 0;
                    offCount = 0;
                    spokenIndex = -1;
                    chooseStep();
                }
            });
        });
    }
    void toggleMute() {
        muted = !muted;
        if (muted && voice != null) voice.stop();
    }
    private void say(String text) {
        if (!muted && voiceReady) voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "turn");
    }
    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 7703,
                new Intent(this, MainActivity.class).putExtra("open_navigation", true)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 7704,
                new Intent(this, NavigationService.class).setAction("end"), PendingIntent.FLAG_IMMUTABLE);
        String text = arrived ? "You’ve arrived" : rerouting ? "Rerouting…"
                : next == null ? "Navigation active"
                : String.format(Locale.getDefault(), "%d m · %s", Math.round(nextMetres), next.text);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(route.destination.label).setContentText(text).setContentIntent(open)
                .setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(
                        null, "End navigation", stop).build()).build();
    }
    @Override public void onDestroy() {
        if (gps != null) gps.removeUpdates(this);
        if (voice != null) voice.shutdown();
        if (active == this) active = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
