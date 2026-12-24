package com.example.rideassistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.widget.Toast;
import java.io.IOException;

public final class LocalPlaybackService extends Service {
    static final String LOAD = "com.example.rideassistant.LOAD_AUDIO";
    private static final String PLAY = "play", PAUSE = "pause", STOP = "stop";
    private static final String CHANNEL = "local_audio_playback";
    private static final int NOTIFICATION_ID = 11;
    private static MediaSession.Token token;
    private static final AudioAttributes MUSIC = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();

    private MediaSession session;
    private MediaPlayer player;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private String title;
    private boolean ready;
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { pause(); }
    };

    static MediaSession.Token sessionToken() { return token; }

    @Override public void onCreate() {
        super.onCreate();
        audio = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(MUSIC)
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause();
                }).build();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Local music", NotificationManager.IMPORTANCE_LOW));
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged, filter);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!SecurityGate.allowed(this)) { stopSelf(startId); return START_NOT_STICKY; }
        String action = intent == null ? null : intent.getAction();
        if (LOAD.equals(action) && intent.getData() != null) {
            load(intent.getData());
        } else if (player == null || STOP.equals(action)) {
            stopSelf();
        } else if (PLAY.equals(action)) {
            play();
        } else if (PAUSE.equals(action)) {
            pause();
        }
        return START_NOT_STICKY;
    }

    private void load(Uri uri) {
        releasePlayer();
        title = "Local audio";
        if (session == null) {
            session = new MediaSession(this, "Ride Assistant local audio");
            session.setSessionActivity(dashboard());
            session.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { play(); }
                @Override public void onPause() { pause(); }
                @Override public void onSeekTo(long position) {
                    if (!ready) return;
                    player.seekTo((int) Math.max(0, Math.min(position, player.getDuration())));
                    publish(player.isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED);
                }
                @Override public void onStop() { stopSelf(); }
            });
        }
        updateSession(PlaybackState.STATE_BUFFERING);
        session.setActive(true);
        token = session.getSessionToken();
        startForeground(NOTIFICATION_ID, notification(PlaybackState.STATE_BUFFERING));

        player = new MediaPlayer();
        player.setAudioAttributes(MUSIC);
        player.setOnPreparedListener(prepared -> {
            if (prepared != player) return;
            ready = true;
            play();
        });
        player.setOnCompletionListener(finished -> {
            if (finished == player) stopSelf();
        });
        player.setOnErrorListener((failed, what, extra) -> {
            if (failed == player) playbackFailed();
            return true;
        });
        try {
            title = displayName(uri);
            updateSession(PlaybackState.STATE_BUFFERING);
            player.setDataSource(this, uri);
            player.prepareAsync();
        } catch (IOException | RuntimeException unavailable) {
            playbackFailed();
        }
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (RuntimeException unsupported) {
            // Some document providers can serve the data without reporting a display name.
        }
        return "Local audio";
    }

    private void play() {
        if (!ready || player.isPlaying()) return;
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            player.start();
            publish(PlaybackState.STATE_PLAYING);
        } else {
            publish(PlaybackState.STATE_PAUSED);
        }
    }

    private void pause() {
        if (!ready || !player.isPlaying()) return;
        player.pause();
        audio.abandonAudioFocusRequest(focus);
        publish(PlaybackState.STATE_PAUSED);
    }

    private void publish(int state) {
        updateSession(state);
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification(state));
    }

    private void updateSession(int state) {
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, ready ? player.getDuration() : -1)
                .build());
        boolean playing = state == PlaybackState.STATE_PLAYING;
        long actions = PlaybackState.ACTION_STOP;
        if (ready) actions |= (playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)
                | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
                .setState(state, ready ? player.getCurrentPosition() : 0, playing ? 1 : 0,
                        SystemClock.elapsedRealtime()).build());
    }

    private Notification notification(int state) {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ride_notification_icon)
                .setContentTitle(title).setContentText("Ride Assistant")
                .setOnlyAlertOnce(true).setContentIntent(dashboard());
        if (state != PlaybackState.STATE_BUFFERING) {
            boolean playing = state == PlaybackState.STATE_PLAYING;
            builder.addAction(new Notification.Action.Builder(
                    playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    playing ? "Pause" : "Play", command(playing ? PAUSE : PLAY)).build());
        }
        builder.addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                "Stop", command(STOP)).build());
        return builder.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0)).build();
    }

    private PendingIntent dashboard() {
        return PendingIntent.getActivity(this, NOTIFICATION_ID,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, LocalPlaybackService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private void playbackFailed() {
        Toast.makeText(this, "Couldn’t play this audio file", Toast.LENGTH_SHORT).show();
        stopSelf();
    }

    private void releasePlayer() {
        ready = false;
        if (player == null) return;
        player.release();
        player = null;
        audio.abandonAudioFocusRequest(focus);
    }

    @Override public void onDestroy() {
        token = null;
        unregisterReceiver(unplugged);
        releasePlayer();
        if (session != null) session.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
