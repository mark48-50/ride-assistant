package com.example.rideassistant;

import android.content.SharedPreferences;
import android.location.Location;
import android.os.SystemClock;
import java.util.ArrayDeque;

final class GpsMode {
    static final String KEY = "gps_mode";
    static final String[] NAMES = {"Balanced", "High accuracy", "Performance"};
    private static final int[] INTERVALS = {1000, 500, 100};

    static int selected(SharedPreferences prefs) {
        return Math.max(0, Math.min(2, prefs.getInt(KEY, 1)));
    }

    static int interval(int mode) { return INTERVALS[mode]; }

    static final class Meter {
        private final ArrayDeque<Long> raw = new ArrayDeque<>();
        private final ArrayDeque<Long> accepted = new ArrayDeque<>();
        Location latest;
        void reset() { raw.clear(); accepted.clear(); latest = null; }
        void add(Location fix, boolean usable) {
            long ms = fix.getElapsedRealtimeNanos() / 1000000L;
            if (latest != null && ms <= latest.getElapsedRealtimeNanos() / 1000000L) return;
            latest = fix;
            raw.add(ms);
            if (usable) accepted.add(ms);
            trim(raw);
            trim(accepted);
        }
        private static void trim(ArrayDeque<Long> values) {
            long oldest = SystemClock.elapsedRealtime() - 5000;
            while (!values.isEmpty() && values.peekFirst() < oldest) values.removeFirst();
        }
        private static double rate(ArrayDeque<Long> values) {
            trim(values);
            if (values.size() < 2) return 0;
            return (values.size() - 1) * 1000.0 / (values.peekLast() - values.peekFirst());
        }
        double rawHz() { return rate(raw); }
        double acceptedHz() { return rate(accepted); }
    }
}
