package com.example.rideassistant;

final class SpeedPolicy {
    enum Band {
        STOPPED(2, 0), SLOW(1, 35), FAST(8, 80);
        final int mode;
        final int volume;
        Band(int mode, int volume) { this.mode = mode; this.volume = volume; }
    }
    private Band settled, candidate;
    private long since;
    private boolean stopReady;
    private static final long SWITCH_DELAY_MS = 5000;

    Band update(double kmh, long now) {
        Band next = kmh <= 2 ? Band.STOPPED : kmh >= 20 && kmh <= 40 ? Band.SLOW
                : kmh > 50 ? Band.FAST : null;
        if (next != candidate) {
            candidate = next;
            since = now;
        }
        stopReady = candidate == Band.STOPPED && now - since >= SWITCH_DELAY_MS;
        if (candidate != null && now - since >= (candidate == Band.SLOW ? 0 : SWITCH_DELAY_MS)) {
            settled = candidate;
        }
        return settled;
    }

    Band pendingBand(long now) {
        return switchAt(now) > now ? candidate : null;
    }

    long switchAt(long now) {
        if (candidate == null || candidate == Band.SLOW || candidate == settled && candidate != Band.STOPPED) return 0;
        long deadline = since + SWITCH_DELAY_MS;
        return deadline > now ? deadline : 0;
    }

    boolean canApply(Band band) {
        return settled == band && (band == Band.STOPPED ? stopReady : candidate == null || candidate == band);
    }

    void resetCandidate() {
        candidate = null;
        stopReady = false;
    }
}
