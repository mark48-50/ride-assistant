package com.example.rideassistant;

/** Asset IDs come from the UseAnimations catalogue. A zero ID uses a native vector. */
enum IconConfig {
    SPEEDOMETER(null, R.drawable.icon_speedometer, 200, false),
    FUEL(null, R.drawable.icon_fuel_pump, 200, false),
    CLOCK("clock", android.R.drawable.ic_lock_idle_alarm, 240, false),
    BACK("arrow-left", android.R.drawable.ic_media_previous, 180, false),
    ROUTE_START("target", android.R.drawable.presence_online, 360, false),
    ROUTE_END("circle", android.R.drawable.presence_busy, 0, false),
    GPS("map", android.R.drawable.ic_menu_mapmode, 480, true),
    PLAY_PAUSE("play-pause", android.R.drawable.ic_media_play, 230, false),
    PREVIOUS("skip-back", android.R.drawable.ic_media_previous, 320, false),
    NEXT("skip-forward", android.R.drawable.ic_media_next, 320, false),
    EARBUDS("headphones", android.R.drawable.ic_lock_silent_mode_off, 320, false),
    ADAPTIVE("toggle", android.R.drawable.checkbox_off_background, 240, false),
    RIDE_DATA("bar-chart-2", android.R.drawable.ic_menu_agenda, 320, false),
    RIDE_DETAILS("visibility-v3", android.R.drawable.ic_menu_view, 250, false);

    final String id;
    final int fallback;
    final int durationMs;
    final boolean canLoop;

    IconConfig(String id, int fallback, int durationMs, boolean canLoop) {
        this.id = id;
        this.fallback = fallback;
        this.durationMs = durationMs;
        this.canLoop = canLoop;
    }
}
