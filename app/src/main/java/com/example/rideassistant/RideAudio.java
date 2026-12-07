package com.example.rideassistant;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;

final class RideAudio {
    private static final int STREAM = AudioManager.STREAM_MUSIC;
    private static final String YMUSIC = "com.kapp.youtube.final";
    private final Context context;
    private final AudioManager audio;
    private final Handler main;
    private MediaController pausedPlayer, resumingPlayer;
    private long pausedAt, resumeDeadline;
    private int pauseVolume, targetVolume, lastFadeStep;
    private boolean pauseConfirmed, fading;
    private String pausedTrack;

    RideAudio(Context context, AudioManager audio, Handler main) {
        this.context = context;
        this.audio = audio;
        this.main = main;
    }

    MediaController currentPlayer() {
        return MusicPlayer.current(context);
    }

    private final MediaController.Callback pauseListener = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            if (state == null) clearPause();
            else if (state.getState() == PlaybackState.STATE_PAUSED) pauseConfirmed = true;
            else if (pauseConfirmed || state.getState() == PlaybackState.STATE_STOPPED) clearPause();
        }

        @Override public void onMetadataChanged(android.media.MediaMetadata metadata) {
            if (!trackKey(metadata).equals(pausedTrack)) clearPause();
        }
        @Override public void onSessionDestroyed() { clearPause(); }
    };

    void pauseAtStop() {
        clearPause();
        cancelRamp();
        MediaController player = currentPlayer();
        if (player == null) {
            if (YMUSIC.equals(MusicPlayer.selected(context))) context.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON)
                    .setComponent(new ComponentName(YMUSIC, "androidx.media.session.MediaButtonReceiver"))
                    .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)));
            return;
        }
        if (state(player) != PlaybackState.STATE_PLAYING) return;
        pausedPlayer = player;
        pausedAt = SystemClock.elapsedRealtime();
        pauseVolume = audio.getStreamVolume(STREAM);
        pausedTrack = trackKey(player.getMetadata());
        player.registerCallback(pauseListener, main);
        player.getTransportControls().pause();
    }

    void onMovement() {
        if (pausedPlayer == null) return;
        MediaController player = pausedPlayer;
        long now = SystemClock.elapsedRealtime();
        int playback = state(player);
        if (!pauseConfirmed && playback == PlaybackState.STATE_PLAYING && now - pausedAt < 1500) return;
        boolean eligible = now - pausedAt < 60_000 && playback == PlaybackState.STATE_PAUSED;
        clearPause();
        if (!eligible || audio.isMusicActive()) return;
        MediaController active = currentPlayer();
        if (active == null || !active.getSessionToken().equals(player.getSessionToken())) return;
        targetVolume = pauseVolume;
        fading = true;
        lastFadeStep = 0;
        setVolume(0);
        resumingPlayer = active;
        resumeDeadline = now + 2200;
        active.getTransportControls().play();
        main.post(waitForResume);
    }

    private final Runnable waitForResume = new Runnable() {
        @Override public void run() {
            int state = state(resumingPlayer);
            if (state == PlaybackState.STATE_PLAYING) {
                resumingPlayer = null;
                main.post(ramp);
            } else if (SystemClock.elapsedRealtime() >= resumeDeadline) {
                cancelRamp();
            } else {
                main.postDelayed(this, 100);
            }
        }
    };

    void applyPercent(int percent) {
        int steps = Math.round(audio.getStreamMaxVolume(STREAM) * percent / 100f);
        targetVolume = steps;
        if (resumingPlayer == null) {
            main.removeCallbacks(ramp);
            main.post(ramp);
        }
    }

    void musicInactive() {
        if (!fading) main.removeCallbacks(ramp);
    }

    private final Runnable ramp = new Runnable() {
        @Override public void run() {
            int current = audio.getStreamVolume(STREAM);
            if (fading && current != lastFadeStep) {
                fading = false;
                return;
            }
            if (current != targetVolume) {
                int step = current + Integer.signum(targetVolume - current);
                setVolume(step);
                if (audio.getStreamVolume(STREAM) == step) {
                    lastFadeStep = step;
                    if (step != targetVolume) {
                        main.postDelayed(this, 230);
                        return;
                    }
                }
            }
            fading = false;
        }
    };

    void cancelRamp() {
        main.removeCallbacks(ramp);
        main.removeCallbacks(waitForResume);
        resumingPlayer = null;
        if (fading && audio.getStreamVolume(STREAM) == lastFadeStep) setVolume(targetVolume);
        fading = false;
    }

    void close() {
        cancelRamp();
        clearPause();
    }

    void clearPause() {
        if (pausedPlayer != null) pausedPlayer.unregisterCallback(pauseListener);
        pausedPlayer = null;
        pauseConfirmed = false;
    }

    private static int state(MediaController controller) {
        PlaybackState playback = controller == null ? null : controller.getPlaybackState();
        return playback == null ? PlaybackState.STATE_NONE : playback.getState();
    }

    private static String trackKey(android.media.MediaMetadata metadata) {
        if (metadata == null) return "";
        android.media.MediaDescription description = metadata.getDescription();
        return description.getMediaId() + "\n" + description.getTitle();
    }

    private void setVolume(int step) {
        try {
            audio.setStreamVolume(STREAM, step, 0);
        } catch (SecurityException rejected) {
            android.util.Log.w("RideAssistant", "Media volume change rejected", rejected);
        }
    }
}
