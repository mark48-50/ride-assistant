package com.example.rideassistant;

/** Asset IDs come from the UseAnimations catalogue. A zero ID uses a native vector. */
enum IconConfig {
    SPEEDOMETER("speedometer-loop", R.drawable.icon_speedometer, 200, false),
    FUEL("fuel-loop", R.drawable.icon_fuel_pump, 200, false),
    CLOCK("clock-loop", android.R.drawable.ic_lock_idle_alarm, 240, false),
    TIMER("timer-loop", android.R.drawable.ic_lock_idle_alarm, 240, false),
    BACK("arrow-left-loop", android.R.drawable.ic_media_previous, 180, false),
    ROUTE_START("target-loop", android.R.drawable.presence_online, 360, false),
    ROUTE_END("circle-loop", android.R.drawable.presence_busy, 0, false),
    GPS("map-loop", android.R.drawable.ic_menu_mapmode, 480, true),
    PLAY_PAUSE("play-pause", android.R.drawable.ic_media_play, 230, false),
    PLAY_LOOP("play-loop", android.R.drawable.ic_media_play, 320, false),
    PAUSE_LOOP("pause-loop", android.R.drawable.ic_media_pause, 320, false),
    PREVIOUS("skip-back-loop", android.R.drawable.ic_media_previous, 320, false),
    NEXT("skip-forward-loop", android.R.drawable.ic_media_next, 320, false),
    CONVERTER("converter-loop", android.R.drawable.ic_menu_share, 320, false),
    PLANNER("planner-loop", android.R.drawable.ic_menu_directions, 320, false),
    AVERAGE("average-loop", android.R.drawable.ic_menu_sort_by_size, 320, false),
    G_FORCE("gforce-loop", android.R.drawable.ic_menu_compass, 320, false),
    TOOLS("tools-loop", android.R.drawable.ic_menu_manage, 320, false),
    CHECK("check-loop", android.R.drawable.checkbox_on_background, 320, false),
    EARBUDS("headphones-loop", android.R.drawable.ic_lock_silent_mode_off, 320, false),
    ADAPTIVE("toggle", android.R.drawable.checkbox_off_background, 240, false),
    SETTINGS_LOOP("gear-loop", android.R.drawable.ic_menu_manage, 320, false),
    RIDE_DATA("bar-chart-2-loop", android.R.drawable.ic_menu_agenda, 320, false),
    RIDE_DETAILS("visibility-v3-loop", android.R.drawable.ic_menu_view, 250, false);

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
