package com.example.rideassistant;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private final TextView title, artist;
    private final Button allow, source;
    private final ImageButton previous, playPause, next;
    private final Runnable browseLocalAudio;
    private MediaController controller;
    private MediaController.Callback callback;
    private Future<?> pendingArt;
    private boolean observing;
    private ThemedSheet playerSheet;
    private MediaSession.Token localToken;

    NowPlayingCard(Context context, Runnable browseLocalAudio) {
        super(context);
        this.browseLocalAudio = browseLocalAudio;
        manager = context.getSystemService(MediaSessionManager.class);
        access = MusicPlayer.access(context);
        setOrientation(VERTICAL);
        setPadding(dp(12), dp(12), dp(12), dp(8));
        setBackground(surface(0xff151b20, 16));

        LinearLayout track = new LinearLayout(context);
        track.setGravity(Gravity.CENTER_VERTICAL);
        addView(track, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        FrameLayout cover = new FrameLayout(context);
        cover.setBackground(surface(0xff233c49, 10));
        cover.setClipToOutline(true);
        track.addView(cover, new LayoutParams(dp(56), dp(56)));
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
        textLayout.setMarginStart(dp(12));
        track.addView(text, textLayout);
        text.addView(label("Now playing", 12, MINT, true));
        title = label("Music", 17, TEXT, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        artist = label("", 13, MUTED, false);
        text.addView(title);
        text.addView(artist);
        source = new Button(context);
        source.setAllCaps(false);
        source.setSingleLine(true);
        source.setEllipsize(TextUtils.TruncateAt.END);
        source.setMaxWidth(dp(119));
        source.setTextSize(12);
        source.setTextColor(MINT);
        source.setPadding(dp(8), 0, dp(8), 0);
        source.setStateListAnimator(null);
        source.setBackground(ripple(0xff1e343d));
        source.setContentDescription("Choose music app");
        source.setOnClickListener(view -> choosePlayer());
        track.addView(source, new LayoutParams(WRAP_CONTENT, dp(48)));

        allow = new Button(context);
        allow.setText("Enable music access");
        allow.setAllCaps(false);
        allow.setTextColor(MINT);
        allow.setBackground(ripple(0xff203c43));
        LayoutParams permissionLayout = new LayoutParams(MATCH_PARENT, dp(48));
        permissionLayout.topMargin = dp(8);
        addView(allow, permissionLayout);
        allow.setOnClickListener(view -> context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));

        LinearLayout controls = new LinearLayout(context);
        controls.setGravity(Gravity.CENTER);
        LayoutParams controlsLayout = new LayoutParams(MATCH_PARENT, dp(52));
        controlsLayout.topMargin = dp(6);
        addView(controls, controlsLayout);
        previous = mediaButton(controls, android.R.drawable.ic_media_previous, "Previous track", 52);
        playPause = mediaButton(controls, android.R.drawable.ic_media_play, "Play", 76);
        next = mediaButton(controls, android.R.drawable.ic_media_next, "Next track", 52);
        previous.setOnClickListener(view -> {
            if (controller != null) controller.getTransportControls().skipToPrevious();
        });
        next.setOnClickListener(view -> {
            if (controller != null) controller.getTransportControls().skipToNext();
        });
        playPause.setOnClickListener(view -> togglePlayback());
        showUnavailable(false);
    }

    void start() {
        if (observing) return;
        try {
            List<MediaController> active = manager.getActiveSessions(access);
            manager.addOnActiveSessionsChangedListener(sessions, access, main);
            observing = true;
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
        Context context = getContext();
        if (playerSheet != null && playerSheet.isShowing()) return;
        playerSheet = new ThemedSheet(context, "Music player");
        playerSheet.message("Play an audio file or open a music player.");
        String selected = MusicPlayer.selected(context);
        playerSheet.button("Follow active player", selected.isEmpty(), () -> changePlayer("", false));
        playerSheet.button("Play audio file", selected.equals(context.getPackageName()), () -> {
            playerSheet.dismiss();
            browseLocalAudio.run();
        });
        for (Map.Entry<String, String> app : MusicPlayer.options(context).entrySet()) {
            String name = app.getKey();
            playerSheet.button(app.getValue(), name.equals(selected), () -> changePlayer(name, true));
        }
        playerSheet.show();
    }

    private void changePlayer(String name, boolean openIfInactive) {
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
        playPause.setImageResource(pause ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        playPause.setContentDescription(controller == null ? "Play audio file" : pause ? "Pause" : "Play");
        setAvailable(playPause, controller == null || (actions & (PlaybackState.ACTION_PLAY_PAUSE
                | (pause ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY))) != 0);
        setAvailable(previous, (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0);
        setAvailable(next, (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0);
    }

    private void togglePlayback() {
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

    private ImageButton mediaButton(LinearLayout controls, int icon, String action, int width) {
        ImageButton button = new ImageButton(getContext());
        button.setContentDescription(action);
        button.setImageResource(icon);
        button.setImageTintList(ColorStateList.valueOf(width > 52 ? MINT : TEXT));
        button.setBackground(ripple(0xff23313b));
        LayoutParams layout = new LayoutParams(dp(width), dp(48));
        layout.setMargins(dp(4), 0, dp(4), 0);
        controls.addView(button, layout);
        return button;
    }

    private void setAvailable(ImageButton button, boolean available) {
        button.setEnabled(available);
        button.setAlpha(available ? 1 : 0.35f);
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
