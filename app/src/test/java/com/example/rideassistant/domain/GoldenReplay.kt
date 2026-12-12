package com.example.rideassistant.domain

import java.io.File
import java.util.Locale

/**
 * Drives [RideSession] and [GaugeMotionModel] the way `tests/golden/GoldenMasterHarness.java`
 * drives its transcription of the Java service and gauge, and writes the same four text files.
 * It only ever reads the committed fixtures. It never regenerates them.
 */
object GoldenReplay {
    const val ARMED_AT = 500L
    private const val ECONOMY = FuelEstimate.DEFAULT_ECONOMY
    private const val FAST = FuelEstimate.DEFAULT_FAST

    class Row(val fix: Fix, val tag: String)

    class Output(
        val ride: List<String>,
        val gauge: List<String>,
        val summary: List<String>,
    )

    private class FakeClock : Clock {
        override fun elapsedRealtimeMs() = 0L
        override fun wallClockMs() = 0L
    }

    fun readFixes(csv: File): List<Row> =
        csv.readLines().drop(1).filter { it.isNotBlank() }.map { line ->
            val c = line.split(",")
            val speedAccuracy = c[4].toDouble()
            Row(
                Fix(
                    elapsedRealtimeMs = c[1].toLong(),
                    arrivalMs = c[0].toLong(),
                    // The file holds the float speed widened to Double and rounded to 9 decimals.
                    speedMps = c[2].toDouble().toFloat(),
                    hasSpeed = c[3].toBoolean(),
                    speedAccuracyMps = if (speedAccuracy >= 0) speedAccuracy.toFloat() else null,
                    accuracyM = c[5].toFloat(),
                    latitude = c[6].toDouble(),
                    longitude = c[7].toDouble(),
                ),
                c[8],
            )
        }

    fun run(fixes: List<Row>): Output {
        val session = RideSession(ARMED_AT, ECONOMY, FAST, FakeClock())
        val gauge = GaugeMotionModel()
        val ride = ArrayList<String>()
        val needle = ArrayList<String>()
        val events = ArrayList<String>()
        var accepted = 0
        var rejected = 0
        var budsMode = 0
        ride += "# arrival_ms decision ... (see GoldenMasterHarness for field meaning)"
        needle += "# t_ms needle_kmh digits_kmh   (every 64 ms, 16 ms frame clock)"

        fun onFix(row: Row) {
            val fix = row.fix
            val now = fix.elapsedRealtimeMs
            val env = Environment(
                headphonesConnected = true,
                musicPlaying = true,
                budsConnected = true,
                autoBuds = true,
                budsMode = budsMode,
            )
            val result = session.onFix(fix, env)
            if (!result.accepted) {
                rejected++
                ride += String.format(Locale.ROOT, "%d REJECT %s", fix.arrivalMs, row.tag)
                return
            }
            accepted++
            val snap = result.snapshot
            val decision = result.decision!!
            gauge.setSpeed(snap.speedKmh.toFloat(), fix.arrivalMs, fix.arrivalMs)
            for (effect in result.effects) {
                when (effect) {
                    is Effect.MovingStarted -> events += "$now MOVING_SINCE"
                    Effect.PauseAtStop -> events += "$now PAUSE_AT_STOP"
                    is Effect.ApplyVolume -> events += "$now VOLUME ${effect.percent}"
                    is Effect.RequestBudsMode -> {
                        events += "$now BUDS_MODE ${effect.mode}"
                        // Immediate acknowledgement, as in the harness.
                        session.onBudsResult(effect.band, acknowledged = true, message = null, manualOverride = false)
                        budsMode = effect.mode
                    }
                    else -> Unit
                }
            }
            val pendingText = decision.pendingBand?.let { "${it.name}@${decision.pendingSwitchAtMs}" } ?: "-"
            ride += String.format(
                Locale.ROOT,
                "%d ACCEPT v=%.3f moving=%b dist=%.6f avg=%.6f top=%.3f fuel=%.8f dial=%d " +
                    "settled=%s pending=%s canApply=%b route=%d",
                fix.arrivalMs, snap.speedKmh, snap.moving, snap.distanceKm,
                snap.averageKmh, snap.topKmh, snap.fuelLitres, snap.dialMax,
                decision.target, pendingText, decision.canApply, snap.routePointCount,
            )
        }

        var next = 0
        var frameNo = 0
        var t = 400L
        while (t <= 141000L) {
            while (next < fixes.size && fixes[next].fix.arrivalMs <= t) onFix(fixes[next++])
            gauge.frame(t)
            if (frameNo % 4 == 0) {
                needle += String.format(Locale.ROOT, "%d %.4f %.4f", t, gauge.displayed, gauge.displayedDigits)
            }
            t += 16
            frameNo++
        }

        val s = session.snapshot()
        val summary = ArrayList<String>()
        summary += String.format(Locale.ROOT, "fixes_total=%d accepted=%d rejected=%d", fixes.size, accepted, rejected)
        summary += String.format(Locale.ROOT, "distance_km=%.6f", s.distanceKm)
        summary += String.format(Locale.ROOT, "average_kmh=%.6f", s.averageKmh)
        summary += String.format(Locale.ROOT, "top_kmh=%.3f", s.topKmh)
        summary += String.format(Locale.ROOT, "observed_ms=%d", s.observedMs)
        summary += String.format(Locale.ROOT, "fuel_used_l=%.8f", s.fuelLitres)
        summary += String.format(Locale.ROOT, "final_dial=%d", s.dialMax)
        summary += String.format(Locale.ROOT, "route_points=%d", s.routePointCount)
        val routeText = StringBuilder()
        for (p in session.route) {
            routeText.append(p.offsetMs).append(',').append(p.lat1e5).append(',')
                .append(p.lon1e5).append(',').append(p.speed10).append(';')
        }
        summary += "route=$routeText"
        summary += "events:"
        for (e in events) summary += "  $e"
        return Output(ride, needle, summary)
    }
}
