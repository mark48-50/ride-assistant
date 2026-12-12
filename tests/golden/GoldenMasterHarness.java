package com.example.rideassistant;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Golden-master harness for the Kotlin migration (Phase 0).
 *
 * It replays one deterministic GPS fix sequence through the REAL Java policy classes
 * (SpeedPolicy, DialRange, FuelEstimate, DialMotion, SpeedForecast) and through a
 * line-by-line transcription of the parts that cannot run off-device because they sit
 * inside Android classes:
 *   - SpeedService.onLocationChanged  (SpeedService.java lines 87-184)
 *   - SpeedGauge.setSpeed / enqueueFix / trackFrame (SpeedGauge.java lines 76-147)
 *
 * Android calls are replaced by their effect: SharedPreferences writes become fields,
 * the T200 acknowledgement is immediate, headphones and music are always present.
 * The transcription is NOT the real service. Treat the output as the specification
 * the Kotlin port must reproduce, and cross-check it on a device when one is available.
 *
 * Usage: GoldenMasterHarness <outputDir>
 * Writes: fixes.csv (inputs), ride-trace.txt (per-fix state), gauge-trace.txt (needle
 * and digit values every 64 ms), summary.txt (final totals and events).
 */
public final class GoldenMasterHarness {
    private static final long ARMED_AT = 500;
    private static final float ECONOMY = FuelEstimate.DEFAULT_ECONOMY;
    private static final float FAST = FuelEstimate.DEFAULT_FAST;

    /** One raw GPS fix as Android would hand it to onLocationChanged. */
    static final class Fix {
        final long arrivalMs, fixMs;
        final double speedMps, speedAccuracy, accuracyM, lat, lon;
        final boolean hasSpeed;
        final String tag;

        Fix(long arrivalMs, long fixMs, double kmh, boolean hasSpeed, double speedAccuracy,
                double accuracyM, double lat, double lon, String tag) {
            this.arrivalMs = arrivalMs;
            this.fixMs = fixMs;
            // Location.getSpeed() returns a float, so quantise exactly as the device does.
            this.speedMps = (float) (kmh / 3.6);
            this.hasSpeed = hasSpeed;
            this.speedAccuracy = speedAccuracy;
            this.accuracyM = accuracyM;
            this.lat = lat;
            this.lon = lon;
            this.tag = tag;
        }
    }

    // ---- Input sequence ---------------------------------------------------------------

    private static double lat = 12.0, lon = 77.0;

    private static void add(List<Fix> out, long t, double kmh, String tag) {
        add(out, t, t, kmh, true, 0.5, 8, tag);
    }

    private static void add(List<Fix> out, long arrival, long t, double kmh, boolean hasSpeed,
            double speedAcc, double acc, String tag) {
        // Deterministic path: heading drifts slowly so the route is not a straight line.
        double heading = Math.toRadians(40 + 25 * Math.sin(t / 30000.0));
        double metres = kmh / 3.6 * 0.5;
        lat += metres * Math.cos(heading) / 111320.0;
        lon += metres * Math.sin(heading) / (111320.0 * Math.cos(Math.toRadians(lat)));
        out.add(new Fix(arrival, t, kmh, hasSpeed, speedAcc, acc, lat, lon, tag));
    }

    static List<Fix> sequence() {
        List<Fix> s = new ArrayList<>();
        add(s, 400, 400, 18, true, 0.5, 8, "reject:before-armed");
        for (long t = 1000; t <= 8000; t += 1000) add(s, t, 0, "stationary");
        for (long t = 9000; t <= 30000; t += 1000) {
            double kmh = 35.0 * (t - 8000) / 22000.0;
            if (t == 20000) {
                add(s, t, kmh, "accel");
                add(s, 20010, 20000, kmh, true, 0.5, 8, "reject:duplicate-timestamp");
            } else if (t == 25000) {
                add(s, t, t, kmh, false, -1, 8, "reject:no-speed");
            } else {
                add(s, t, kmh, "accel");
            }
        }
        for (long t = 31000; t <= 45000; t += 1000) {
            double kmh = 35 + (t - 30000) / 14000.0 * 23;
            if (t == 35000) add(s, t, t, kmh, true, 2.5, 8, "reject:speed-accuracy-2.5");
            else if (t == 40000) add(s, 43500, t, kmh, true, 0.5, 8, "reject:stale-3500ms");
            else if (t >= 41000 && t <= 43000) continue; // GPS hiccup: 39000 -> 44000 is exactly 5000 ms
            else add(s, t, kmh, "accel-to-cruise");
        }
        for (long t = 46000; t <= 75000; t += 1000) {
            double kmh = 60 + 2 * Math.sin((t - 46000) / 3000.0);
            if (t == 50000) add(s, t, t, kmh, true, 0.5, 45, "poor-position-accuracy");
            else if (t == 55000) add(s, t, t, kmh, true, 2.0, 8, "speed-accuracy-boundary-2.0");
            else add(s, t, kmh, "cruise");
        }
        add(s, 61010, 59500, 61, true, 0.5, 8, "reject:out-of-order");
        for (long t = 76000; t <= 85000; t += 1000) add(s, t, 60.0 * (85000 - t) / 9000.0, "brake");
        for (long t = 86000; t <= 95000; t += 1000) add(s, t, 0, "stopped");
        // 7 s gap with no fixes (95000 -> 102000): excluded from distance and average.
        for (long t = 102000; t <= 120000; t += 500) add(s, t, 85.0 * (t - 102000) / 18000.0, "accel-500ms");
        for (long t = 120500; t <= 126000; t += 500) add(s, t, 85, "fast-hold");
        for (long t = 126500; t <= 132000; t += 500) add(s, t, 85.0 * (132000 - t) / 5500.0, "hard-brake");
        for (long t = 132500; t <= 140000; t += 500) add(s, t, 0, "stopped-2");
        s.sort((a, b) -> Long.compare(a.arrivalMs, b.arrivalMs));
        return s;
    }

    // ---- SpeedService.onLocationChanged transcription ----------------------------------

    private final SpeedPolicy policy = new SpeedPolicy();
    private final DialRange dialRange = new DialRange();
    private final List<long[]> route = new ArrayList<>();
    private long lastRoutePoint = -1, lastFix, lastAttempt, observedMs, movingSince;
    private double sum, previousSpeed, top, distanceKm, fuelUsed;
    private int dial = DialRange.LOW, budsMode;
    private boolean pauseSent, busy;
    private SpeedPolicy.Band applied, volumeApplied;
    private final List<String> events = new ArrayList<>();
    private int accepted, rejected;

    /** Returns null when the fix is rejected, otherwise the accepted speed in km/h. */
    private String onLocationChanged(Fix fix, PrintWriter trace, GaugeModel gauge) {
        long now = fix.fixMs;
        if (!fix.hasSpeed || (fix.speedAccuracy >= 0 && fix.speedAccuracy > 2)
                || now < ARMED_AT || fix.arrivalMs - now > 3000 || now <= lastFix) {
            rejected++;
            trace.printf(Locale.ROOT, "%d REJECT %s%n", fix.arrivalMs, fix.tag);
            return null;
        }
        accepted++;
        double speed = Math.round(fix.speedMps * 3600.0) / 1000.0;
        boolean contiguous = lastFix != 0 && now - lastFix <= 5000;
        boolean continuousDial = contiguous && now - lastFix <= 2000;
        if (!contiguous) policy.resetCandidate();
        if (movingSince == 0 && speed > 2) {
            movingSince = now;
            events.add(now + " MOVING_SINCE");
        }
        if (movingSince != 0 && lastFix >= movingSince && contiguous) {
            long interval = now - lastFix;
            double segmentSpeed = (previousSpeed + speed) / 2;
            double segmentSpeedMillis = segmentSpeed * interval;
            sum += segmentSpeedMillis;
            distanceKm = sum / 3600000;
            observedMs += interval;
            fuelUsed += FuelEstimate.segmentLitres(previousSpeed, speed, interval, ECONOMY, FAST);
        }
        previousSpeed = speed;
        lastFix = now;
        if (movingSince != 0) {
            if (fix.accuracyM <= 30 && (lastRoutePoint < 0 || now - lastRoutePoint >= 2000)) {
                route.add(new long[] {now - movingSince, Math.round(fix.lat * 100000),
                        Math.round(fix.lon * 100000), Math.round(speed * 10)});
                lastRoutePoint = now;
            }
            top = Math.max(top, speed);
            dial = dialRange.update(speed, now, continuousDial);
        }
        SpeedPolicy.Band target = policy.update(speed, now);
        SpeedPolicy.Band pending = policy.pendingBand(now);
        long switchAt = pending != null && budsMode != pending.mode ? policy.switchAt(now) : 0;
        String pendingText = pending == null ? "-" : pending.name() + "@" + switchAt;
        gauge.setSpeed((float) speed, fix.arrivalMs, fix.arrivalMs);

        // Audio and earbud decisions. Headphones, music and earbuds are always present.
        if (speed > 2) pauseSent = false;
        if (target != null && policy.canApply(target)) {
            if (target == SpeedPolicy.Band.STOPPED && movingSince != 0 && !pauseSent) {
                pauseSent = true;
                events.add(now + " PAUSE_AT_STOP");
            }
            if (target == SpeedPolicy.Band.STOPPED) {
                volumeApplied = null;
            } else if (target != volumeApplied) {
                events.add(now + " VOLUME " + target.volume);
                volumeApplied = target;
            }
            if (!(target == applied && budsMode == target.mode) && !busy && now - lastAttempt >= 5000) {
                busy = true;
                lastAttempt = now;
                events.add(now + " BUDS_MODE " + target.mode);
                applied = target; // immediate acknowledgement
                budsMode = target.mode;
                busy = false;
            }
        }
        trace.printf(Locale.ROOT,
                "%d ACCEPT v=%.3f moving=%b dist=%.6f avg=%.6f top=%.3f fuel=%.8f dial=%d "
                        + "settled=%s pending=%s canApply=%b route=%d%n",
                fix.arrivalMs, speed, movingSince != 0, distanceKm,
                observedMs > 0 ? sum / observedMs : 0, top, fuelUsed, dial,
                target, pendingText, target != null && policy.canApply(target), route.size());
        return "ok";
    }

    // ---- SpeedGauge transcription (animators enabled, no startup sweep) ----------------

    static final class GaugeModel {
        final DialMotion motion = new DialMotion(), digitMotion = new DialMotion();
        long lastFix = -1, fixIntervalMs = 1000, forecastUntil;
        float displayed, displayedDigits, speed, forecast, brakingStrength;
        boolean tracking;

        void setSpeed(float value, long fixTime, long now) {
            if (fixTime <= lastFix) return;
            long interval = lastFix < 0 ? 0 : fixTime - lastFix;
            if (interval > 0 && interval <= 2000) fixIntervalMs = (fixIntervalMs * 2 + interval) / 3;
            lastFix = fixTime;
            float next = Math.max(0, value);
            brakingStrength = SpeedForecast.brakingStrength(speed, next, interval);
            forecast = SpeedForecast.target(speed, next, interval);
            forecastUntil = forecast == next ? 0
                    : fixTime + Math.min(1600, Math.max(700, fixIntervalMs + 200));
            speed = next;
            motion.retarget(now < forecastUntil ? forecast : speed, now, displayed, fixIntervalMs,
                    brakingStrength);
            digitMotion.retarget(speed, now, displayedDigits, fixIntervalMs, brakingStrength);
            if (tracking) return;
            if (!motion.hasPending(now) && !digitMotion.hasPending(now) && now >= forecastUntil) return;
            tracking = true;
        }

        void frame(long now) {
            if (!tracking) return;
            if (forecastUntil != 0 && now >= forecastUntil) {
                forecastUntil = 0;
                motion.retarget(speed, now, displayed, fixIntervalMs);
            }
            displayed = motion.speedAt(now);
            displayedDigits = digitMotion.speedAt(now);
            if (!motion.hasPending(now) && !digitMotion.hasPending(now) && forecastUntil == 0) tracking = false;
        }
    }

    /**
     * Cross-check scenario: the 30-speed input used by tests/GoldenRide.java (written by an
     * independent transcription), so the two harnesses can be compared on identical data.
     * Index 10 has poor horizontal accuracy and index 27 follows a 6 s gap.
     */
    static List<Fix> compatSequence() {
        int[] speeds = {0, 0, 0, 0, 0, 0, 10, 25, 42, 55, 56, 57, 57, 57, 57, 58, 77, 64, 38,
                24, 9, 0, 0, 0, 0, 0, 0, 24, 31, 38};
        List<Fix> s = new ArrayList<>();
        long time = 10000;
        for (int i = 0; i < speeds.length; i++) {
            if (i != 0) time += i == 27 ? 6000 : 1000;
            add(s, time, time, speeds[i], true, 0.5, i == 10 ? 45 : 8, "compat");
        }
        return s;
    }

    public static void main(String[] args) throws IOException {
        Path out = Paths.get(args.length > 0 ? args[0] : "tests/golden");
        Files.createDirectories(out);
        List<Fix> fixes = args.length > 1 && "compat".equals(args[1]) ? compatSequence() : sequence();

        try (PrintWriter csv = new PrintWriter(Files.newBufferedWriter(out.resolve("fixes.csv"), StandardCharsets.UTF_8))) {
            csv.println("arrival_ms,fix_ms,speed_mps,has_speed,speed_accuracy_mps,accuracy_m,lat,lon,tag");
            for (Fix f : fixes) {
                csv.printf(Locale.ROOT, "%d,%d,%.9f,%b,%.2f,%.1f,%.7f,%.7f,%s%n", f.arrivalMs, f.fixMs,
                        f.speedMps, f.hasSpeed, f.speedAccuracy, f.accuracyM, f.lat, f.lon, f.tag);
            }
        }

        GoldenMasterHarness h = new GoldenMasterHarness();
        GaugeModel gauge = new GaugeModel();
        try (PrintWriter ride = new PrintWriter(Files.newBufferedWriter(out.resolve("ride-trace.txt"), StandardCharsets.UTF_8));
                PrintWriter needle = new PrintWriter(Files.newBufferedWriter(out.resolve("gauge-trace.txt"), StandardCharsets.UTF_8))) {
            ride.println("# arrival_ms decision ... (see GoldenMasterHarness for field meaning)");
            needle.println("# t_ms needle_kmh digits_kmh   (every 64 ms, 16 ms frame clock)");
            int next = 0;
            int frameNo = 0;
            for (long t = 400; t <= 141000; t += 16, frameNo++) {
                while (next < fixes.size() && fixes.get(next).arrivalMs <= t) {
                    h.onLocationChanged(fixes.get(next++), ride, gauge);
                }
                gauge.frame(t);
                if (frameNo % 4 == 0) {
                    needle.printf(Locale.ROOT, "%d %.4f %.4f%n", t, gauge.displayed, gauge.displayedDigits);
                }
            }
        }

        try (PrintWriter summary = new PrintWriter(Files.newBufferedWriter(out.resolve("summary.txt"), StandardCharsets.UTF_8))) {
            summary.printf(Locale.ROOT, "fixes_total=%d accepted=%d rejected=%d%n", fixes.size(), h.accepted, h.rejected);
            summary.printf(Locale.ROOT, "distance_km=%.6f%n", h.distanceKm);
            summary.printf(Locale.ROOT, "average_kmh=%.6f%n", h.observedMs > 0 ? h.sum / h.observedMs : 0);
            summary.printf(Locale.ROOT, "top_kmh=%.3f%n", h.top);
            summary.printf(Locale.ROOT, "observed_ms=%d%n", h.observedMs);
            summary.printf(Locale.ROOT, "fuel_used_l=%.8f%n", h.fuelUsed);
            summary.printf(Locale.ROOT, "final_dial=%d%n", h.dial);
            summary.printf(Locale.ROOT, "route_points=%d%n", h.route.size());
            StringBuilder routeText = new StringBuilder();
            for (long[] p : h.route) routeText.append(p[0]).append(',').append(p[1]).append(',')
                    .append(p[2]).append(',').append(p[3]).append(';');
            summary.println("route=" + routeText);
            summary.println("events:");
            for (String e : h.events) summary.println("  " + e);
        }
        System.out.println("Golden master written to " + out.toAbsolutePath()
                + " (" + h.accepted + " accepted, " + h.rejected + " rejected fixes).");
    }
}
