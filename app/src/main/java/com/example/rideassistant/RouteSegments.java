package com.example.rideassistant;

final class RouteSegments {
    interface Visitor {
        void draw(int firstPoint, int lastPoint, boolean belowAverage);
    }

    static boolean connected(long[] times, int end) {
        long gap = times[end] - times[end - 1];
        return gap >= 0 && gap <= 5000;
    }

    static boolean slow(double[] speeds, int end, double average) {
        double pace = (speeds[end - 1] + speeds[end]) / 2;
        return pace > 2 && pace < average;
    }

    // Adjacent runs of different colors share the point where the color changes.
    static void visit(long[] times, double[] speeds, double average, Visitor visitor) {
        int end = 1;
        while (end < times.length) {
            if (!connected(times, end)) {
                end++;
                continue;
            }
            int start = end - 1;
            boolean below = slow(speeds, end, average);
            end++;
            while (end < times.length && connected(times, end)
                    && slow(speeds, end, average) == below) end++;
            visitor.draw(start, end - 1, below);
        }
    }
}
