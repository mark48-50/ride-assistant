package com.example.rideassistant;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class MusicPlayer {
    private static final String TRACK_APP = "selected_package";

    static ComponentName access(Context context) {
        return new ComponentName(context, MusicAccessService.class);
    }

    static String selected(Context context) {
        return prefs(context).getString(TRACK_APP, "");
    }

    static void select(Context context, String packageName) {
        prefs(context).edit().putString(TRACK_APP, packageName).apply();
    }

    static List<MediaController> sessions(Context context) {
        MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
        List<MediaController> active;
        try {
            active = manager.getActiveSessions(access(context));
        } catch (SecurityException missingAccess) {
            active = Collections.emptyList();
        }
        return withLocalSession(context, active);
    }

    static List<MediaController> withLocalSession(Context context, List<MediaController> active) {
        List<MediaController> players = active == null ? Collections.emptyList() : active;
        MediaSession.Token token = LocalPlaybackService.sessionToken();
        if (token == null) return players;
        for (MediaController player : players) {
            if (token.equals(player.getSessionToken())) return players;
        }
        List<MediaController> combined = new ArrayList<>(players);
        combined.add(new MediaController(context, token));
        return combined;
    }

    static MediaController current(Context context) {
        return current(sessions(context), selected(context));
    }

    static MediaController current(List<MediaController> sessions, String selected) {
        MediaController first = null;
        if (sessions == null) return null;
        for (MediaController player : sessions) {
            if (!selected.isEmpty() && !selected.equals(player.getPackageName())) continue;
            if (first == null) first = player;
            PlaybackState state = player.getPlaybackState();
            if (state != null && (state.getState() == PlaybackState.STATE_PLAYING
                    || state.getState() == PlaybackState.STATE_BUFFERING)) return player;
        }
        return first;
    }

    static Map<String, String> options(Context context) {
        Map<String, String> apps = new LinkedHashMap<>();
        String[] supported = {"com.kapp.youtube.final", "com.spotify.music",
                "com.google.android.apps.youtube.music", "com.google.android.youtube",
                "org.videolan.vlc", "com.google.android.music", "com.miui.player",
                "com.apple.android.music", "com.amazon.mp3", "com.soundcloud.android",
                "com.jio.media.jiobeats", "com.gaana", "com.bsbportal.music",
                "com.pandora.android", "deezer.android.app", "com.aspiro.tidal"};
        for (String name : supported) {
            if (launch(context, name) != null) apps.putIfAbsent(name, label(context, name));
        }
        for (MediaController player : sessions(context)) {
            String name = player.getPackageName();
            if (apps.containsKey(name)) apps.put(name, label(context, name));
        }
        return apps;
    }

    static Intent launch(Context context, String packageName) {
        return context.getPackageManager().getLaunchIntentForPackage(packageName);
    }

    static String label(Context context, String packageName) {
        PackageManager manager = context.getPackageManager();
        try {
            return manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString();
        } catch (PackageManager.NameNotFoundException unavailable) {
            switch (packageName) {
                case "com.kapp.youtube.final": return "YMusic";
                case "com.spotify.music": return "Spotify";
                case "com.google.android.apps.youtube.music": return "YouTube Music";
                default: return packageName;
            }
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("ride_music", Context.MODE_PRIVATE);
    }
}
