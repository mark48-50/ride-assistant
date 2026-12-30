package com.example.rideassistant;

/** Keys written only by the removed earbud mode feature. */
final class RetiredPreferences {
    static boolean matches(String key) {
        return "buds_mode".equals(key) || "buds_manual_override".equals(key)
                || "buds_next_mode".equals(key) || "buds_switch_at".equals(key)
                || key.startsWith("buds_support_");
    }
}
