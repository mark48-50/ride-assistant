package com.example.rideassistant;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

final class RideTheme {
    static final String KEY = "appearance_mode";
    static final String[] MODES = {"System", "Dark", "Light"};
    private RideTheme() {}

    static int selected(Context context) {
        int value = context.getSharedPreferences("ride_appearance", Context.MODE_PRIVATE).getInt(KEY, 0);
        return Math.max(0, Math.min(2, value));
    }

    static boolean light(Context context) {
        int mode = selected(context);
        return mode == 2 || mode == 0 && (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES;
    }

    static void select(Activity activity, int mode) {
        if (mode == selected(activity)) return;
        activity.getSharedPreferences("ride_appearance", Context.MODE_PRIVATE).edit()
                .putInt(KEY, mode).apply();
        applyNightMode(activity);
        if (activity instanceof MainActivity && activity.getPackageName().endsWith(".rntest")) {
            ((MainActivity) activity).applyTheme();
        } else {
            activity.recreate();
        }
    }

    /** Lets Android draw the splash screen and window in the chosen look before any of our code runs. */
    static void applyNightMode(Context context) {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        int mode = selected(context);
        context.getSystemService(android.app.UiModeManager.class).setApplicationNightMode(
                mode == 1 ? android.app.UiModeManager.MODE_NIGHT_YES
                        : mode == 2 ? android.app.UiModeManager.MODE_NIGHT_NO
                        : android.app.UiModeManager.MODE_NIGHT_AUTO);
    }

    private static org.json.JSONObject palette;

    /** A token from react-native-ui/colors.json, the palette React Native also reads. */
    static int color(Context context, String token) {
        try {
            if (palette == null) {
                try (java.io.InputStream in = context.getAssets().open("colors.json")) {
                    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[4096];
                    for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                    palette = new org.json.JSONObject(out.toString("UTF-8"));
                }
            }
            return android.graphics.Color.parseColor(
                    palette.getJSONObject(light(context) ? "light" : "dark").getString(token));
        } catch (java.io.IOException | org.json.JSONException broken) {
            throw new IllegalStateException("colors.json: " + token, broken);
        }
    }

    /** A token as CSS text for one look, for the map pages. */
    static String token(Context context, String name, boolean light) {
        color(context, name);
        return palette.optJSONObject(light ? "light" : "dark").optString(name);
    }

    static int back(Context c) { return color(c, "nativeBg"); }
    static int panel(Context c) { return color(c, "nativePanel"); }
    static int ink(Context c) { return color(c, "ink"); }
    static int muted(Context c) { return color(c, "muted"); }
    static int line(Context c) { return color(c, "line"); }
    static int accent(Context c) { return color(c, "nativeAccent"); }
}
