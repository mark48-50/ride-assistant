package com.example.rideassistant.domain

/**
 * Animation timing and Lottie asset id for each icon, with no Android references.
 *
 * `assetId` names a file in the UseAnimations catalogue. A null id means the icon is a native
 * vector. The Java enum also held a platform drawable fallback for each icon. That lookup moves
 * to the UI layer in Phase 5, keyed by this enum.
 */
enum class IconConfig(val assetId: String?, val durationMs: Int, val canLoop: Boolean) {
    SPEEDOMETER(null, 200, false),
    FUEL(null, 200, false),
    CLOCK("clock", 240, false),
    BACK("arrow-left", 180, false),
    ROUTE_START("target", 360, false),
    ROUTE_END("circle", 0, false),
    GPS("map", 480, true),
    PLAY_PAUSE("play-pause", 230, false),
    PREVIOUS("skip-back", 320, false),
    NEXT("skip-forward", 320, false),
    EARBUDS("headphones", 320, false),
    ADAPTIVE("toggle", 240, false),
    RIDE_DATA("bar-chart-2", 320, false),
    RIDE_DETAILS("visibility-v3", 250, false),
}
