package com.example.rideassistant;

final class DialRange {
    private long qualifyingSince = -1;
    private boolean expanded;

    boolean update(double speed, long time, boolean contiguous) {
        boolean qualifies = expanded ? speed < 40 : speed > 50;
        if (!contiguous || !qualifies) qualifyingSince = -1;
        if (qualifies && qualifyingSince < 0) qualifyingSince = time;
        if (qualifyingSince >= 0 && time - qualifyingSince >= (expanded ? 5000 : 3000)) {
            expanded = !expanded;
            qualifyingSince = -1;
        }
        return expanded;
    }
}
