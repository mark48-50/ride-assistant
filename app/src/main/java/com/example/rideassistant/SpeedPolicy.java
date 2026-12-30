package com.example.rideassistant;

final class SpeedPolicy {
    enum Band {
        STOPPED(0), SLOW(35), FAST(80);
        final int volume;
        Band(int volume) { this.volume = volume; }
    }
    private Band settled, candidate;
    private long since;
    private boolean stopReady;
    private static final long SETTLE_MS = 5000;

    Band update(double kmh, long now) {
        Band next = kmh <= 2 ? Band.STOPPED : kmh >= 20 && kmh <= 40 ? Band.SLOW
                : kmh > 50 ? Band.FAST : null;
        if (next != candidate) {
            candidate = next;
            since = now;
        }
        stopReady = candidate == Band.STOPPED && now - since >= SETTLE_MS;
        if (candidate != null && now - since >= (candidate == Band.SLOW ? 0 : SETTLE_MS)) {
            settled = candidate;
        }
        return settled;
    }

    boolean canApply(Band band) {
        return settled == band && (band == Band.STOPPED ? stopReady : candidate == null || candidate == band);
    }

    void resetCandidate() {
        candidate = null;
        stopReady = false;
    }
}
