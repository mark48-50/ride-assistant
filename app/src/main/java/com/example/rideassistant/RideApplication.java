package com.example.rideassistant;

import android.app.Application;
import android.content.SharedPreferences;

/** Starts the optional secure-release gate before any Activity or service loads app state. */
public final class RideApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        SecurityGate.start(this);
        removeRetiredPreferences();
    }

    /** Drops settings left by the removed earbud mode feature; everything else is kept. */
    private void removeRetiredPreferences() {
        SharedPreferences stored = getSharedPreferences("ride_speed", MODE_PRIVATE);
        SharedPreferences.Editor edit = null;
        for (String key : stored.getAll().keySet()) {
            if (!RetiredPreferences.matches(key)) continue;
            if (edit == null) edit = stored.edit();
            edit.remove(key);
        }
        if (edit != null) edit.apply();
    }
}
