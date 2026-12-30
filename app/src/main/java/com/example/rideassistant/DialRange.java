package com.example.rideassistant;

final class DialRange {
    static final int LOW = 50, MID = 70, HIGH = 120; // HIGH is only the fixed (non-adaptive) dial.
    static final long STEP_UP_MS = 15_000, STEP_DOWN_MS = 5_000;
    static final String KEY = "dial_max";
    private int range = LOW, candidate = LOW;
    private long qualifyingSince;

    int update(double speed, long time, boolean contiguous) {
        int next = range;
        if (range == LOW && speed > 45) next = MID;
        else if (range == MID && speed < 40) next = LOW;

        if (!contiguous || next != candidate) qualifyingSince = time;
        candidate = next;
        if (candidate != range && time - qualifyingSince >= (range == LOW ? STEP_UP_MS : STEP_DOWN_MS)) {
            range = candidate;
        }
        return range;
    }
}
