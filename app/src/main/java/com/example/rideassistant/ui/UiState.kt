package com.example.rideassistant.ui

import androidx.compose.runtime.Immutable
import java.util.Locale

/** The petrol panel, already formatted. Port of `FuelPanel.refresh()`. */
@Immutable
data class FuelUi(
    val tank: String = "Fuel unknown",
    val range: String = "Set tank capacity",
    val low: Boolean = false,
    val scaleEnd: String = "Capacity unknown",
    val days: String = "Distance after your first completed ride",
    val remainingL: Float = -1f,
    val capacityL: Float = 0f,
    val reserveL: Float = 0f,
    val rangeKm: Int = 0,
    /** Cue counter, bumped when the readout changes so the icon plays once. */
    val cue: Int = 0,
)

@Immutable
data class DashboardUi(
    val riding: Boolean = false,
    val rideStatus: String = "",
    val clock: String = "",
    val summaryTitle: String = "Current ride",
    val distance: String = "0.00 km",
    val duration: String = "00:00:00",
    val average: String = "0.0 km/h",
    val top: String = "0.0 km/h",
    val adaptive: Boolean = true,
    val earbudsPresent: Boolean = false,
    val budsConnected: Boolean = false,
    val autoOn: Boolean = false,
    val budsText: String = "No earbuds connected",
    val earbudsColorOn: Boolean = false,
    /** Segment index of the confirmed earbud mode, or -1. */
    val confirmedIndex: Int = -1,
    val pendingIndex: Int = -1,
    val pulseText: String = "",
    val needsNearby: Boolean = false,
    val volume: String = "Media volume: 0%",
    val message: String = "",
    val resumeMs: Long = 0,
    val fuel: FuelUi = FuelUi(),
    val cueSpeed: Int = 0,
    val cueClock: Int = 0,
    val cueDuration: Int = 0,
    val cueEarbuds: Int = 0,
    val cueLive: Int = 0,
)

/** One saved ride as the list shows it. */
@Immutable
data class RideItem(
    val id: Long,
    val number: Int,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val distanceKm: Double,
    val averageKmh: Double,
    val topKmh: Double,
    val fuelLitres: Double?,
    val fuelCost: Double?,
    val latest: Boolean,
)

/** What setup needs to know about the phone right now. */
@Immutable
data class SetupUi(
    val locationAllowed: Boolean = false,
    val nearbyAllowed: Boolean = false,
    val notificationsAllowed: Boolean = false,
    val musicAccess: Boolean = false,
    val locationOn: Boolean = false,
    val wifiOn: Boolean = false,
)

@Immutable
data class AccuracyWarning(val missing: String, val gpsOn: Boolean, val wifiOn: Boolean)

sealed interface UiEvent {
    data class OpenTrip(val item: RideItem) : UiEvent
    data object RequestLocation : UiEvent
    data object RequestNearby : UiEvent
    data object RequestNotifications : UiEvent
    data object PickAudioFile : UiEvent
    data object ShowLowFuel : UiEvent

    /** A short message about the mileage Ride Assistant just worked out, or why it could not. */
    data class Mileage(val title: String, val body: String) : UiEvent
}

internal fun metric(value: Float, suffix: String, decimals: Int = 1): String =
    String.format(Locale.getDefault(), "%.${decimals}f $suffix", value)

internal fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

internal fun modeName(mode: Int): String = when (mode) {
    8 -> "Noise Cancellation"
    1 -> "Normal"
    2 -> "Transparency"
    else -> "Unknown"
}

/** Segment order is ANC, Normal, Transparency. */
internal fun modePosition(mode: Int): Int = when (mode) {
    8 -> 0
    1 -> 1
    2 -> 2
    else -> -1
}

internal fun printable(value: Float): String =
    if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

internal fun parseNumber(text: String): Double =
    text.trim().replace(',', '.').toDoubleOrNull() ?: Double.NaN
