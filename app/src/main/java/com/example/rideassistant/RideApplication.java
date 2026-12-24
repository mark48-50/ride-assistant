package com.example.rideassistant;

import android.app.Application;

/** Starts the optional secure-release gate before any Activity or service loads app state. */
public final class RideApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        SecurityGate.start(this);
    }
}
