package com.example.rideassistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Locale;

final class RideNotification {
    static final int ID = 9;
    static final String RIDE_ID = "notification_ride";
    private static final String CHANNEL = "gps_ride_priority";
    private static final String PREVIOUS = "com.example.rideassistant.PREVIOUS";
    private static final String PLAY = "com.example.rideassistant.PLAY";
    static final String PAUSE = "com.example.rideassistant.PAUSE";
    private static final String NEXT = "com.example.rideassistant.NEXT";
    private final Context context;
    private final long rideId;
    private final SharedPreferences stats;
    private final AudioManager audio;
    private final NotificationManager manager;
    private final PendingIntent open;

    RideNotification(Context context, long rideId, SharedPreferences stats, AudioManager audio) {
        this.context = context;
        this.rideId = rideId;
        this.stats = stats;
        this.audio = audio;
        manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Live ride updates",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        manager.createNotificationChannel(channel);
        open = PendingIntent.getActivity(context, ID, new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
    }

    boolean visible() {
        return manager.areNotificationsEnabled()
                && manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    void update(MediaController player) {
        manager.notify(ID, build(player));
    }

    Notification build(MediaController player) {
        long fix = stats.getLong("live_fix", -1);
        long started = stats.getLong("ride_moving_wall", 0);
        long now = SystemClock.elapsedRealtime();
        boolean timerRunning = started > 0 && stats.getLong(RideHistory.PAUSED_AT, 0) == 0;
        boolean fresh = fix >= rideId && now - fix <= 3000;
        String number = fresh ? Integer.toString(Math.round(stats.getFloat("live_speed", 0))) : "—";
        String speed = number + " km/h";
        String status = fix < rideId ? "Waiting for GPS"
                : !fresh ? "GPS lost" : started == 0 ? "Waiting to move" : "Live ride";
        String heading = "Ride · " + (fresh && started > 0 ? speed : status);
        String distance = String.format(Locale.getDefault(), "%.2f km", stats.getFloat("live_distance", 0));
        float fuel = stats.getFloat(FuelTracking.REMAINING, -1);
        String summary = distance + (fuel < 0 ? "" : " · Fuel " +
                (int) Math.floor(FuelTracking.remainingRange(stats)) + " km left");
        boolean refill = fuel >= 0 && FuelTracking.needsRefill(stats);
        String averages = "Avg " + Math.round(stats.getFloat("live_average", 0)) + " · Max "
                + Math.round(stats.getFloat("live_top", 0)) + " km/h";
        String audioStatus = earbudStatus();
        int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (maximum > 0) audioStatus += " · Vol "
                + Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / maximum) + "%";
        RemoteViews compact = new RemoteViews(context.getPackageName(), R.layout.ride_notification_compact);
        compact.setTextViewText(R.id.ride_compact_speed, fresh ? speed : number);
        compact.setTextViewText(R.id.ride_compact_details,
                (fresh && started > 0 ? "" : status + "\n") + summary);
        RemoteViews expanded = new RemoteViews(context.getPackageName(), R.layout.ride_notification_expanded);
        expanded.setTextViewText(R.id.ride_expanded_speed, number);
        expanded.setTextViewText(R.id.ride_expanded_status, status);
        long elapsed = started > 0 ? RideHistory.duration(stats, stats.getLong("ride_moving_since", now), now) : 0;
        expanded.setChronometer(R.id.ride_expanded_time, now - elapsed, null, timerRunning);
        expanded.setTextViewText(R.id.ride_expanded_distance, summary + (refill ? " · Refill soon" : ""));
        if (refill) expanded.setTextColor(R.id.ride_expanded_distance, 0xffff8079);
        expanded.setTextViewText(R.id.ride_expanded_stats, averages);
        expanded.setViewVisibility(R.id.ride_expanded_stats, started > 0 ? View.VISIBLE : View.GONE);
        expanded.setTextViewText(R.id.ride_expanded_audio, audioStatus);
        expanded.setViewVisibility(R.id.ride_expanded_track, View.GONE);
        Notification.Builder notice = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ride_notification_icon)
                .setColor(0xff30f2e4).setCategory(Notification.CATEGORY_NAVIGATION)
                .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentTitle(heading).setContentText(summary)
                .setShowWhen(timerRunning);
        if (timerRunning) notice.setWhen(System.currentTimeMillis() - elapsed).setUsesChronometer(true);
        if (Build.VERSION.SDK_INT >= 31) notice.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (player != null && T200Controller.hasHeadphoneOutput(context)) {
            MediaMetadata metadata = player.getMetadata();
            MediaDescription track = metadata == null ? null : metadata.getDescription();
            if (track != null && !TextUtils.isEmpty(track.getTitle())) {
                String trackLine = MusicPlayer.label(context, player.getPackageName()) + " · " + track.getTitle();
                if (!TextUtils.isEmpty(track.getSubtitle())) trackLine += " · " + track.getSubtitle();
                expanded.setTextViewText(R.id.ride_expanded_track, trackLine);
                expanded.setViewVisibility(R.id.ride_expanded_track, View.VISIBLE);
                notice.setContentText(summary + " · " + track.getTitle());
            }
            addMediaActions(notice, player.getPlaybackState());
        }
        return notice.setCustomContentView(compact).setCustomHeadsUpContentView(compact)
                .setCustomBigContentView(expanded).setStyle(new Notification.DecoratedCustomViewStyle()).build();
    }

    private String earbudStatus() {
        String name = T200Controller.connectedAudioName(context);
        if (!T200Controller.isConnected(context)) return name.isEmpty() ? "No earbuds connected" : name;
        int mode = stats.getInt("buds_mode", 0);
        return name + (mode == 8 ? " · ANC" : mode == 1 ? " · Normal"
                : mode == 2 ? " · Transparency" : "");
    }

    private void addMediaActions(Notification.Builder notice, PlaybackState state) {
        if (state == null) return;
        long actions = state.getActions();
        boolean playing = isPlaying(state);
        if ((actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0) {
            addAction(notice, PREVIOUS, android.R.drawable.ic_media_previous, "Previous");
        }
        if ((actions & (PlaybackState.ACTION_PLAY_PAUSE
                | (playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY))) != 0) {
            addAction(notice, playing ? PAUSE : PLAY,
                    playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    playing ? "Pause" : "Play");
        }
        if ((actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0) {
            addAction(notice, NEXT, android.R.drawable.ic_media_next, "Next");
        }
    }

    private void addAction(Notification.Builder notice, String command, int icon, String label) {
        Intent intent = new Intent(context, SpeedService.class).setAction(command).putExtra(RIDE_ID, rideId);
        PendingIntent action = PendingIntent.getService(context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        notice.addAction(new Notification.Action.Builder(Icon.createWithResource(context, icon), label, action).build());
    }

    static void control(MediaController player, String command) {
        PlaybackState state = player == null ? null : player.getPlaybackState();
        if (state == null) return;
        long actions = state.getActions();
        MediaController.TransportControls controls = player.getTransportControls();
        switch (command) {
            case PREVIOUS:
                if ((actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0) controls.skipToPrevious();
                break;
            case NEXT:
                if ((actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0) controls.skipToNext();
                break;
            case PLAY:
            case PAUSE:
                boolean play = PLAY.equals(command);
                if (play == isPlaying(state)) break;
                if (play && (actions & PlaybackState.ACTION_PLAY) != 0) controls.play();
                else if (!play && (actions & PlaybackState.ACTION_PAUSE) != 0) controls.pause();
                else if ((actions & PlaybackState.ACTION_PLAY_PAUSE) != 0) {
                    int key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
                    player.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
                    player.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
                }
                break;
            default:
                break;
        }
    }

    private static boolean isPlaying(PlaybackState state) {
        int value = state.getState();
        return value == PlaybackState.STATE_PLAYING || value == PlaybackState.STATE_BUFFERING
                || value == PlaybackState.STATE_CONNECTING;
    }
}
