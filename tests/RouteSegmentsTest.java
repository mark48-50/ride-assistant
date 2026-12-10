package com.example.rideassistant;

import java.util.ArrayList;
import java.util.List;

public class RouteSegmentsTest {
    private static void expect(long[] times, double[] speeds, double average, String expected) {
        List<String> lines = new ArrayList<>();
        RouteSegments.visit(times, speeds, average, (start, end, slow) ->
                lines.add(start + "-" + end + (slow ? " slow" : " normal")));
        if (!String.join(", ", lines).equals(expected)) throw new AssertionError(lines);
    }

    public static void main(String[] args) {
        expect(new long[0], new double[0], 30, "");
        expect(new long[]{0}, new double[]{20}, 30, "");
        expect(new long[]{0, 1000, 2000, 3000, 4000}, new double[]{10, 10, 40, 40, 10},
                30, "0-2 slow, 2-3 normal, 3-4 slow");
        expect(new long[]{0, 5000, 10001, 11001, 10000}, new double[]{30, 30, 30, 30, 30},
                30, "0-1 normal, 2-3 normal");
        expect(new long[]{0, 1000}, new double[]{0, 2}, 30, "0-1 normal");
        System.out.println("Five route segmentation cases passed.");
    }
}
