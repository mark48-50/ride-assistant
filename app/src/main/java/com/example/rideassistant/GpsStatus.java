package com.example.rideassistant;

/** The one-line GPS reading beside the Ride dial, from the last accepted fix only. */
final class GpsStatus {
    private GpsStatus() {}

    static String label(boolean riding, boolean hasReading, long ageMs, float accuracyM) {
        if (!riding) return "";
        if (!hasReading) return "Waiting for GPS";
        if (ageMs > 3000) return "Signal lost \u00b7 " + ageMs / 1000 + " s";
        if (accuracyM < 0) return "GPS fix";
        String quality = accuracyM <= 10 ? "Good" : accuracyM <= 25 ? "Fair" : "Weak";
        return quality + " \u00b7 \u00b1" + Math.round(accuracyM) + " m";
    }
}
