package com.example.rideassistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.SystemClock;
import android.view.KeyEvent;

final class RideAudio {
    private static final int STREAM = AudioManager.STREAM_MUSIC;
    static final String RESUME_UNTIL = "music_resume_until";
    private static final String MANUAL_CONTROL = "manual_music_control";
    static final long RESUME_WINDOW_MS = 120_000;
    private static final int STOP_FADE_MS = 1100;
    private final Context context;
    private final AudioManager audio;
    private final Handler main;
    private final SharedPreferences stats;
    private MediaController pausedPlayer;
    private long pausedAt, resumeUntil, lastMovingFix = -1, attemptUntil;
    private int attempts;
    private int pauseVolume, targetVolume, lastFadeStep;
    private int stopFadeStep = -1;
    private boolean pauseRequested, pauseConfirmed, fading, attempting;
    private String pausedTrack, selectedPackage;

    RideAudio(Context context, AudioManager audio, Handler main, SharedPreferences stats) {
        this.context = context;
        this.audio = audio;
        this.main = main;
        this.stats = stats;
        stats.registerOnSharedPreferenceChangeListener(manualControl);
    }

    static void userControl(Context context) {
        context.getSharedPreferences("ride_speed", Context.MODE_PRIVATE).edit()
                .putLong(MANUAL_CONTROL, SystemClock.elapsedRealtimeNanos()).apply();
    }

    private final SharedPreferences.OnSharedPreferenceChangeListener manualControl = (prefs, key) -> {
        if (MANUAL_CONTROL.equals(key)) clearPause();
    };

    MediaController currentPlayer() {
        return MusicPlayer.current(context);
    }

    private final MediaController.Callback pauseListener = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            checkResume();
        }

        @Override public void onMetadataChanged(android.media.MediaMetadata metadata) {
            if (pausedPlayer != null && !trackKey(metadata).equals(pausedTrack)) clearPause();
        }
        @Override public void onSessionDestroyed() { clearPause(); }
    };

    void pauseAtStop() {
        if (!T200Controller.hasHeadphoneOutput(context)) return;
        MediaController player = currentPlayer();
        if (state(player) != PlaybackState.STATE_PLAYING) return;
        clearPause();
        cancelRamp();
        pausedPlayer = player;
        pauseVolume = audio.getStreamVolume(STREAM);
        stopFadeStep = pauseVolume;
        pausedTrack = trackKey(player.getMetadata());
        selectedPackage = MusicPlayer.selected(context);
        player.registerCallback(pauseListener, main);
        main.post(stopFade);
    }

    void onSpeed(double speed, long fixTime) {
        lastMovingFix = speed > 2 ? fixTime : -1;
        if (pausedPlayer != null && speed > 2) {
            if (pauseRequested) checkResume();
            else clearPause();
        }
    }

    private final Runnable stopFade = new Runnable() {
        @Override public void run() {
            if (pausedPlayer == null) return;
            if (!T200Controller.hasHeadphoneOutput(context) || state(pausedPlayer) != PlaybackState.STATE_PLAYING
                    || !selectedPackage.equals(MusicPlayer.selected(context))) {
                clearPause();
                return;
            }
            int current = audio.getStreamVolume(STREAM);
            if (current != stopFadeStep) {
                // A rider or the player changed the volume during the fade.
                pauseVolume = current;
                stopFadeStep = -1;
            } else if (current > 0) {
                setVolume(current - 1);
                if (audio.getStreamVolume(STREAM) == current - 1) {
                    stopFadeStep = current - 1;
                    main.postDelayed(this, Math.max(35, STOP_FADE_MS / Math.max(1, pauseVolume)));
                    return;
                }
            }
            pausedAt = SystemClock.elapsedRealtime();
            pauseRequested = true;
            RideNotification.control(pausedPlayer, RideNotification.PAUSE);
            main.postDelayed(waitForResume, 150);
        }
    };

    private void checkResume() {
        main.removeCallbacks(waitForResume);
        if (pausedPlayer == null || !pauseRequested) return;
        long now = SystemClock.elapsedRealtime();
        int playback = state(pausedPlayer);
        if (!T200Controller.hasHeadphoneOutput(context)
                || !selectedPackage.equals(MusicPlayer.selected(context))
                || playback == PlaybackState.STATE_NONE || playback == PlaybackState.STATE_STOPPED
                || playback == PlaybackState.STATE_ERROR) {
            clearPause();
            return;
        }
        if (pauseConfirmed && playback == PlaybackState.STATE_PLAYING) {
            boolean resumed = attempting;
            attempting = false;
            clearPause();
            if (resumed) main.post(ramp);
            return;
        }
        if (pauseConfirmed ? now >= resumeUntil : now - pausedAt >= 3000) {
            clearPause();
            return;
        }
        if (playback == PlaybackState.STATE_PAUSED && !pauseConfirmed) {
            pauseConfirmed = true;
            resumeUntil = now + RESUME_WINDOW_MS;
            stats.edit().putLong(RESUME_UNTIL, resumeUntil).apply();
        }
        if (attempting && now >= attemptUntil) {
            cancelRamp();
            attemptUntil = now + 750;
        }
        if (!attempting && now >= attemptUntil && pauseConfirmed && playback == PlaybackState.STATE_PAUSED
                && lastMovingFix >= 0 && now - lastMovingFix <= 3000) {
            MediaController active = currentPlayer();
            if (active != null && !active.getSessionToken().equals(pausedPlayer.getSessionToken())
                    && state(active) == PlaybackState.STATE_PLAYING) {
                clearPause();
                return;
            }
            tryResume(now);
        }
        main.postDelayed(waitForResume, 250);
    }

    private void tryResume(long now) {
        int current = audio.getStreamVolume(STREAM);
        if (stopFadeStep >= 0 && current != stopFadeStep) pauseVolume = current;
        stopFadeStep = -1;
        targetVolume = pauseVolume;
        fading = true;
        attempting = true;
        setVolume(0);
        lastFadeStep = audio.getStreamVolume(STREAM);
        attemptUntil = now + 2500;
        if (attempts++ == 0) {
            pausedPlayer.getTransportControls().play();
        } else {
            // An explicit PLAY key is safe to retry even if the player is slow to update.
            int key = KeyEvent.KEYCODE_MEDIA_PLAY;
            boolean sent = pausedPlayer.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            pausedPlayer.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            if (!sent) pausedPlayer.getTransportControls().play();
        }
    }

    private final Runnable waitForResume = this::checkResume;

    void applyPercent(int percent) {
        int steps = Math.round(audio.getStreamMaxVolume(STREAM) * percent / 100f);
        targetVolume = steps;
        if (!attempting) {
            main.removeCallbacks(ramp);
            main.post(ramp);
        }
    }

    void musicInactive() {
        if (!fading) main.removeCallbacks(ramp);
    }

    void headphonesDisconnected() {
        stopFadeStep = -1;
        clearPause();
        cancelRamp();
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
        attempting = false;
        if (fading && audio.getStreamVolume(STREAM) == lastFadeStep) setVolume(targetVolume);
        fading = false;
    }

    void close() {
        clearPause();
        cancelRamp();
        stats.unregisterOnSharedPreferenceChangeListener(manualControl);
    }

    void clearPause() {
        main.removeCallbacks(stopFade);
        main.removeCallbacks(waitForResume);
        if (attempting) cancelRamp();
        if (pausedPlayer != null) pausedPlayer.unregisterCallback(pauseListener);
        pausedPlayer = null;
        pauseRequested = false;
        pauseConfirmed = false;
        attemptUntil = 0;
        attempts = 0;
        if (stopFadeStep >= 0 && stopFadeStep < pauseVolume && audio.getStreamVolume(STREAM) == stopFadeStep) {
            targetVolume = pauseVolume;
            lastFadeStep = stopFadeStep;
            fading = true;
            main.removeCallbacks(ramp);
            main.post(ramp);
        }
        stopFadeStep = -1;
        if (stats.contains(RESUME_UNTIL)) stats.edit().remove(RESUME_UNTIL).apply();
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
