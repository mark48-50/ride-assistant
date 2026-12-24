package com.example.rideassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.net.ssl.HttpsURLConnection;

final class NowPlayingCard extends LinearLayout {
    private static final int TEXT = 0xfff3f6fc, MUTED = 0xffadb9c9, MINT = 0xff30f2e4;
    private final MediaSessionManager manager;
    private final ComponentName access;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService artworkLoader = Executors.newSingleThreadExecutor();
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::selectSession;
    private final ImageView artwork;
    private final TextView heading, title, artist;
    private final Button allow, source;
    private final AnimatedIcon previous, next, playPause;
    private final TextView resumeCountdown;
    private final ResumeOutline resumeOutline = new ResumeOutline();
    private final SeekBar progress;
    private final TextView elapsed, total;
    private long durationMs = -1;
    private long resumeRemainingMs;
    private android.graphics.drawable.Drawable encodedArtwork;
    private String artworkData = "";
    private boolean scrubbing;
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (observing) main.postDelayed(this, 250);
        }
    };
    private final Runnable browseLocalAudio;
    private MediaController controller;
    private MediaController.Callback callback;
    private Future<?> pendingArt;
    private boolean observing;
    private ThemedSheet playerSheet;
    private MediaSession.Token localToken;

    NowPlayingCard(Context context, Runnable browseLocalAudio) {
        this(context, browseLocalAudio, false);
    }

    NowPlayingCard(Context context, Runnable browseLocalAudio, boolean compact) {
        super(context);
        this.browseLocalAudio = browseLocalAudio;
        manager = context.getSystemService(MediaSessionManager.class);
        access = MusicPlayer.access(context);
        setOrientation(VERTICAL);
        setPadding(dp(compact ? 8 : 0), dp(compact ? 3 : 7), dp(compact ? 4 : 0), dp(compact ? 3 : 6));

        LinearLayout track = new LinearLayout(context);
        track.setGravity(Gravity.CENTER_VERTICAL);
        addView(track, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        FrameLayout cover = new FrameLayout(context);
        cover.setBackground(surface(0xff233c49, 10));
        cover.setClipToOutline(true);
        int coverSize = dp(compact ? 42 : 62);
        track.addView(cover, new LayoutParams(coverSize, coverSize));
        TextView note = label("♫", 25, MINT, false);
        note.setGravity(Gravity.CENTER);
        note.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        cover.addView(note, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        artwork = new ImageView(context);
        artwork.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artwork.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        cover.addView(artwork, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

        LinearLayout text = new LinearLayout(context);
        text.setOrientation(VERTICAL);
        LayoutParams textLayout = new LayoutParams(0, WRAP_CONTENT, 1);
        textLayout.setMarginStart(dp(8));
        track.addView(text, textLayout);
        heading = label("Now playing", 12, MINT, true);
        text.addView(heading);
        title = label("Music", compact ? 14 : 17, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        artist = label("", 13, MUTED, false);
        text.addView(title);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        text.addView(artist);
        source = new Button(context);
        source.setAllCaps(false);
        source.setSingleLine(true);
        source.setEllipsize(TextUtils.TruncateAt.END);
        source.setMinWidth(0);
        source.setMinimumWidth(0);
        source.setMinHeight(0);
        source.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        source.setTextSize(12);
        source.setTextColor(MINT);
        source.setPadding(0, 0, dp(3), 0);
        source.setStateListAnimator(null);
        source.setBackground(AnimatedIcon.actionBackground());
        source.setTooltipText("Choose music app");
        source.setContentDescription("Choose music app");
        source.setOnClickListener(view -> choosePlayer());
        text.addView(source, new LayoutParams(MATCH_PARENT, dp(28)));
        text.setMinimumHeight(dp(48));
        text.setOnClickListener(view -> choosePlayer());

        allow = new Button(context);
        allow.setText("Enable music access");
        allow.setAllCaps(false);
        allow.setTextColor(MINT);
        allow.setBackground(ripple(0xff203c43));
        LayoutParams permissionLayout = new LayoutParams(MATCH_PARENT, dp(48));
        permissionLayout.topMargin = dp(8);
        addView(allow, permissionLayout);
        allow.setOnClickListener(view -> {
            if (controlsReady()) context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        });

        progress = new SeekBar(context);
        progress.setMax(1000);
        progress.setProgressTintList(ColorStateList.valueOf(MINT));
        progress.setThumbTintList(ColorStateList.valueOf(MINT));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xff354249));
        LayoutParams progressLayout = new LayoutParams(MATCH_PARENT, dp(compact ? 18 : 28));
        progressLayout.leftMargin = dp(65);
        addView(progress, progressLayout);
        LinearLayout times = new LinearLayout(context);
        LayoutParams timesLayout = new LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        timesLayout.leftMargin = dp(71);
        addView(times, timesLayout);
        elapsed = label("0:00", 11, MUTED, false);
        total = label("0:00", 11, MUTED, false);
        times.addView(elapsed, new LayoutParams(0, WRAP_CONTENT, 1));
        times.addView(total);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { scrubbing = true; }
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser && durationMs > 0) elapsed.setText(time(durationMs * value / 1000));
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                scrubbing = false;
                if (controlsReady() && controller != null && durationMs > 0 && canSeek())
                    controller.getTransportControls().seekTo(durationMs * bar.getProgress() / 1000);
            }
        });

        LinearLayout controls = new LinearLayout(context);
        controls.setGravity(Gravity.CENTER);
        track.addView(controls, new LayoutParams(WRAP_CONTENT, dp(48)));
        previous = mediaButton(controls, IconConfig.PREVIOUS, 48, TEXT);
        playPause = mediaButton(controls, IconConfig.PLAY_PAUSE, 48, MINT);
        playPause.setForeground(resumeOutline);
        next = mediaButton(controls, IconConfig.NEXT, 48, TEXT);
        previous.action("Previous track", view -> {
            if (controlsReady() && controller != null) {
                RideAudio.userControl(getContext());
                controller.getTransportControls().skipToPrevious();
            }
        });
        next.action("Next track", view -> {
            if (controlsReady() && controller != null) {
                RideAudio.userControl(getContext());
                controller.getTransportControls().skipToNext();
            }
        });
        playPause.action("Play", view -> togglePlayback());
        resumeCountdown = label("", 12, MINT, false);
        resumeCountdown.setGravity(Gravity.CENTER);
        resumeCountdown.setVisibility(GONE);
        addView(resumeCountdown, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        showUnavailable(false);
    }

    void setMusicEnabled(boolean enabled) {
        if (isEnabled() == enabled) return;
        setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.45f);
        heading.setText(enabled ? "Now playing" : "Connect earbuds for music controls");
        source.setEnabled(enabled);
        allow.setEnabled(enabled);
        if (!enabled) {
            if (playerSheet != null) playerSheet.dismiss();
            setResumeCountdown(0);
        }
        renderPlayback(controller == null ? null : controller.getPlaybackState());
    }

    private boolean controlsReady() {
        return isEnabled() && T200Controller.hasHeadphoneOutput(getContext());
    }

    void setResumeCountdown(long remainingMs) {
        if (!isEnabled()) remainingMs = 0;
        resumeRemainingMs = Math.max(0, remainingMs);
        long seconds = Math.max(0, remainingMs + 999) / 1000;
        resumeCountdown.setVisibility(seconds > 0 ? VISIBLE : GONE);
        if (seconds > 0) {
            String value = "Auto resume on move · " + time(seconds * 1000);
            if (!TextUtils.equals(resumeCountdown.getText(), value)) resumeCountdown.setText(value);
        }
        resumeOutline.update(Math.min(1, seconds * 1000f / RideAudio.RESUME_WINDOW_MS));
    }

    /** Read-only presentation data for the isolated React screen. Media ownership stays here. */
    Bundle reactState() {
        Bundle state = new Bundle();
        state.putBoolean("enabled", isEnabled());
        state.putBoolean("accessNeeded", allow.getVisibility() == VISIBLE);
        state.putString("title", title.getText().toString());
        state.putString("artist", artist.getText().toString());
        state.putString("source", source.getText().toString());
        state.putString("elapsed", elapsed.getText().toString());
        state.putString("total", total.getText().toString());
        state.putInt("progress", progress.getProgress());
        state.putBoolean("seekable", progress.isEnabled());
        state.putBoolean("playing", shouldPause(controller == null ? null : controller.getPlaybackState()));
        state.putBoolean("previous", previous.isEnabled());
        state.putBoolean("next", next.isEnabled());
        state.putBoolean("playAvailable", playPause.isEnabled());
        state.putDouble("resumeFraction", Math.min(1d, resumeRemainingMs / (double) RideAudio.RESUME_WINDOW_MS));
        state.putString("resumeText", resumeCountdown.getVisibility() == VISIBLE
                ? resumeCountdown.getText().toString() : "");
        android.graphics.drawable.Drawable image = artwork.getDrawable();
        if (image != encodedArtwork) {
            encodedArtwork = image;
            artworkData = "";
            if (image instanceof BitmapDrawable) {
                Bitmap bitmap = ((BitmapDrawable) image).getBitmap();
                if (bitmap != null && !bitmap.isRecycled()) {
                    Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 96, 96, true);
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    scaled.compress(Bitmap.CompressFormat.JPEG, 75, bytes);
                    if (scaled != bitmap) scaled.recycle();
                    artworkData = "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP);
                }
            }
        }
        state.putString("artwork", artworkData);
        return state;
    }

    void reactAction(String command) {
        switch (command) {
            case "source": source.performClick(); break;
            case "access": allow.performClick(); break;
            case "previous": previous.performClick(); break;
            case "play": playPause.performClick(); break;
            case "next": next.performClick(); break;
            default: break;
        }
    }

    void reactSeek(double fraction) {
        if (controlsReady() && controller != null && durationMs > 0 && canSeek()) {
            controller.getTransportControls().seekTo((long) (durationMs * Math.max(0d, Math.min(1d, fraction))));
        }
    }

    private final class ResumeOutline extends android.graphics.drawable.Drawable {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline = new Path(), remaining = new Path();
        private final PathMeasure length = new PathMeasure();
        private float fraction;

        void update(float next) {
            if (fraction == next) return;
            fraction = next;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            if (fraction <= 0) return;
            float inset = dp(2);
            android.graphics.Rect bounds = getBounds();
            float radius = bounds.height() / 2f - inset;
            outline.rewind();
            outline.addRoundRect(bounds.left + inset, bounds.top + inset,
                    bounds.right - inset, bounds.bottom - inset, radius, radius, Path.Direction.CW);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(inset);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(0x5530f2e4);
            canvas.drawPath(outline, stroke);
            length.setPath(outline, true);
            remaining.rewind();
            length.getSegment(0, length.getLength() * fraction, remaining, true);
            stroke.setColor(MINT);
            canvas.drawPath(remaining, stroke);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    void start() {
        if (observing) return;
        try {
            List<MediaController> active = manager.getActiveSessions(access);
            manager.addOnActiveSessionsChangedListener(sessions, access, main);
            observing = true;
            main.removeCallbacks(progressTick);
            main.post(progressTick);
            allow.setVisibility(GONE);
            selectSession(active);
        } catch (SecurityException missingAccess) {
            selectSession(Collections.emptyList());
        }
    }

    void refreshLocalSession() {
        if (!Objects.equals(localToken, LocalPlaybackService.sessionToken())) {
            selectSession(MusicPlayer.sessions(getContext()));
        }
    }

    void stop() {
        if (observing) manager.removeOnActiveSessionsChangedListener(sessions);
        observing = false;
        main.removeCallbacks(progressTick);
        unbind();
    }

    void close() {
        stop();
        if (playerSheet != null) playerSheet.dismiss();
        artworkLoader.shutdownNow();
    }

    private void selectSession(List<MediaController> active) {
        localToken = LocalPlaybackService.sessionToken();
        Context context = getContext();
        MediaController session = MusicPlayer.current(
                MusicPlayer.withLocalSession(context, active), MusicPlayer.selected(context));
        if (session != null) {
            allow.setVisibility(GONE);
            if (controller == null || !controller.getSessionToken().equals(session.getSessionToken())) bind(session);
            return;
        }
        unbind();
        showUnavailable(observing);
    }

    private void choosePlayer() {
        if (!controlsReady()) return;
        Context context = getContext();
        if (playerSheet != null && playerSheet.isShowing()) return;
        playerSheet = new ThemedSheet(context, "Music player");
        playerSheet.message("Play an audio file or open a music player.");
        String selected = MusicPlayer.selected(context);
        playerSheet.button("Follow active player", selected.isEmpty(), () -> changePlayer("", false));
        playerSheet.button("Play audio file", selected.equals(context.getPackageName()), () -> {
            playerSheet.dismiss();
            if (controlsReady()) browseLocalAudio.run();
        });
        for (Map.Entry<String, String> app : MusicPlayer.options(context).entrySet()) {
            String name = app.getKey();
            playerSheet.button(app.getValue(), name.equals(selected), () -> changePlayer(name, true));
        }
        playerSheet.show();
    }

    private void changePlayer(String name, boolean openIfInactive) {
        if (!controlsReady()) return;
        Context context = getContext();
        MusicPlayer.select(context, name);
        playerSheet.dismiss();
        List<MediaController> active = MusicPlayer.sessions(context);
        selectSession(active);
        if (openIfInactive && MusicPlayer.current(active, name) == null) {
            Intent launch = MusicPlayer.launch(context, name);
            if (launch != null) context.startActivity(launch);
        }
    }

    private void bind(MediaController session) {
        unbind();
        controller = session;
        source.setText(MusicPlayer.label(getContext(), session.getPackageName()));
        callback = new MediaController.Callback() {
            @Override public void onMetadataChanged(MediaMetadata metadata) {
                if (session == controller) renderTrack(metadata);
            }

            @Override public void onPlaybackStateChanged(PlaybackState playback) {
                if (session == controller) renderPlayback(playback);
            }

            @Override public void onSessionDestroyed() {
                if (session == controller) selectSession(MusicPlayer.sessions(getContext()));
            }
        };
        session.registerCallback(callback, main);
        renderTrack(session.getMetadata());
        renderPlayback(session.getPlaybackState());
    }

    private void unbind() {
        if (controller != null) controller.unregisterCallback(callback);
        controller = null;
        callback = null;
        durationMs = -1;
        updateProgress();
        clearArtwork();
    }

    private void showUnavailable(boolean hasAccess) {
        allow.setVisibility(hasAccess ? GONE : VISIBLE);
        String selected = MusicPlayer.selected(getContext());
        boolean local = getContext().getPackageName().equals(selected);
        String app = local ? "Local audio" : selected.isEmpty() ? "" : MusicPlayer.label(getContext(), selected);
        source.setText(app.isEmpty() ? "Choose player" : app);
        title.setText(app.isEmpty() ? "Music" : app);
        artist.setText(local ? "Choose an audio file."
                : app.isEmpty() ? "Play a file or start a track in your music app." : "Start a track in " + app);
        renderPlayback(null);
    }

    private void renderTrack(MediaMetadata metadata) {
        clearArtwork();
        durationMs = metadata == null ? -1 : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
        updateProgress();
        MediaDescription description = metadata == null ? null : metadata.getDescription();
        CharSequence trackTitle = description == null ? null : description.getTitle();
        CharSequence performer = metadata == null ? null : metadata.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (TextUtils.isEmpty(performer) && description != null) performer = description.getSubtitle();
        String app = MusicPlayer.label(getContext(), controller.getPackageName());
        title.setText(TextUtils.isEmpty(trackTitle) ? app : trackTitle);
        artist.setText(TextUtils.isEmpty(performer) ? "" : performer);
        if (description == null) return;
        Bitmap cover = description.getIconBitmap();
        if (cover != null) {
            artwork.setImageBitmap(cover);
        } else {
            loadArtwork(description.getIconUri());
        }
    }

    private void clearArtwork() {
        if (pendingArt != null) {
            pendingArt.cancel(true);
            pendingArt = null;
        }
        artwork.setImageDrawable(null);
        artwork.setTag(null);
    }

    @android.annotation.TargetApi(28)
    private void loadArtwork(Uri uri) {
        if (uri == null || Build.VERSION.SDK_INT < 28) return;
        Object request = new Object();
        artwork.setTag(request);
        int size = dp(112);
        pendingArt = artworkLoader.submit(() -> {
            try {
                ImageDecoder.Source image = artworkSource(uri);
                if (image == null || Thread.currentThread().isInterrupted()) return;
                Bitmap bitmap = ImageDecoder.decodeBitmap(image,
                        (decoder, info, source) -> {
                            int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                            decoder.setTargetSampleSize(Math.max(1, longest / size));
                        });
                main.post(() -> {
                    if (artwork.getTag() == request) artwork.setImageBitmap(bitmap);
                });
            } catch (IOException | IllegalArgumentException | SecurityException ignored) {
                // The track may have no artwork accessible to other apps.
            }
        });
    }

    @android.annotation.TargetApi(28)
    private ImageDecoder.Source artworkSource(Uri uri) throws IOException {
        String scheme = uri.getScheme();
        if ("content".equals(scheme) || "android.resource".equals(scheme)) {
            return ImageDecoder.createSource(getContext().getContentResolver(), uri);
        }
        if (!"https".equals(scheme)) return null;
        HttpsURLConnection connection = (HttpsURLConnection) new URL(uri.toString()).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(2500);
        connection.setReadTimeout(2500);
        final int maxBytes = 1024 * 1024;
        try {
            if (connection.getResponseCode() != 200 || connection.getContentLength() > maxBytes) return null;
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int count;
                while ((count = input.read(chunk)) != -1) {
                    if (Thread.currentThread().isInterrupted() || bytes.size() + count > maxBytes) return null;
                    bytes.write(chunk, 0, count);
                }
                return ImageDecoder.createSource(ByteBuffer.wrap(bytes.toByteArray()));
            }
        } finally {
            connection.disconnect();
        }
    }

    private void renderPlayback(PlaybackState playback) {
        long actions = playback == null ? 0 : playback.getActions();
        boolean pause = shouldPause(playback);
        playPause.showState(pause, isEnabled());
        String action = controller == null ? "Play audio file" : pause ? "Pause" : "Play";
        playPause.setContentDescription(action);
        playPause.setTooltipText(action);
        setAvailable(playPause, controller == null || (actions & (PlaybackState.ACTION_PLAY_PAUSE
                | (pause ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY))) != 0);
        setAvailable(previous, (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0);
        setAvailable(next, (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0);
        updateProgress();
    }

    private boolean canSeek() {
        PlaybackState state = controller == null ? null : controller.getPlaybackState();
        return state != null && (state.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
    }

    private void updateProgress() {
        PlaybackState state = controller == null ? null : controller.getPlaybackState();
        boolean available = durationMs > 0 && state != null;
        progress.setEnabled(isEnabled() && available && canSeek());
        progress.setAlpha(available ? 1f : 0.35f);
        total.setText(available ? time(durationMs) : "0:00");
        if (scrubbing) return;
        long position = state == null ? 0 : state.getPosition();
        if (state != null && state.getState() == PlaybackState.STATE_PLAYING)
            position += (long) ((SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime())
                    * state.getPlaybackSpeed());
        position = available ? Math.max(0, Math.min(durationMs, position)) : 0;
        elapsed.setText(time(position));
        progress.setProgress(available ? (int) (position * 1000 / durationMs) : 0);
    }

    private static String time(long ms) {
        long seconds = Math.max(0, ms) / 1000;
        return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60);
    }

    private void togglePlayback() {
        if (!controlsReady()) return;
        RideAudio.userControl(getContext());
        if (controller == null) {
            browseLocalAudio.run();
            return;
        }
        PlaybackState playback = controller.getPlaybackState();
        if (playback == null) return;
        long actions = playback.getActions();
        boolean pause = shouldPause(playback);
        if (pause && (actions & PlaybackState.ACTION_PAUSE) != 0) {
            controller.getTransportControls().pause();
        } else if (!pause && (actions & PlaybackState.ACTION_PLAY) != 0) {
            controller.getTransportControls().play();
        } else if ((actions & PlaybackState.ACTION_PLAY_PAUSE) != 0) {
            int code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            controller.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            controller.dispatchMediaButtonEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        }
    }

    private static boolean shouldPause(PlaybackState playback) {
        return playback != null && (playback.getState() == PlaybackState.STATE_PLAYING
                || playback.getState() == PlaybackState.STATE_BUFFERING
                || playback.getState() == PlaybackState.STATE_CONNECTING);
    }

    private AnimatedIcon mediaButton(LinearLayout controls, IconConfig icon, int width, int tint) {
        AnimatedIcon button = new AnimatedIcon(getContext(), icon, tint);
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        LayoutParams layout = new LayoutParams(dp(width), dp(48));
        controls.addView(button, layout);
        return button;
    }

    private void setAvailable(android.view.View button, boolean available) {
        button.setEnabled(isEnabled() && available);
        button.setAlpha(!isEnabled() || available ? 1 : 0.35f);
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private RippleDrawable ripple(int fill) {
        return new RippleDrawable(ColorStateList.valueOf(0x3330f2e4), surface(fill, 24), null);
    }

    private GradientDrawable surface(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), 0xff354249);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
