package com.example.rideassistant;

final class DialRange {
    static final int LOW = 60, MID = 90, HIGH = 120;
    static final String KEY = "dial_max";
    private int range = LOW, candidate = LOW;
    private long qualifyingSince;

    int update(double speed, long time, boolean contiguous) {
        if (speed > 75) {
            candidate = range = HIGH;
            return range;
        }
        int next = range;
        if (range == LOW && speed > 50) next = MID;
        else if (range != LOW && speed < 40) next = LOW;
        else if (range == HIGH && speed < 65) next = MID;

        if (!contiguous || next != candidate) qualifyingSince = time;
        candidate = next;
        if (candidate != range && time - qualifyingSince >= (range == LOW ? 3000 : 5000)) {
            range = candidate;
        }
        return range;
    }
}
