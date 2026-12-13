package com.example.rideassistant.replay

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import com.example.rideassistant.data.ServiceOverrides
import com.example.rideassistant.domain.Effect
import com.example.rideassistant.domain.Fix
import com.example.rideassistant.service.EnvironmentProbe
import com.example.rideassistant.service.LocationSource
import com.example.rideassistant.service.RideActions
import com.example.rideassistant.domain.SpeedPolicy
import com.example.rideassistant.bluetooth.T200Protocol

/**
 * DEBUG AND BENCHMARK BUILDS ONLY. Replays `tests/golden/fixes.csv` through the real service on
 * a thread named `ride-gps`, so audio decisions and frame times can be measured without riding.
 * It is compiled from `src/replay`, which only those two build types include, and is started
 * only by instrumentation. The release build must contain nothing named Replay.
 */
class ReplayLocationSource(
    private val context: Context,
    private val armedAtMs: Long,
    private val speedFactor: Double = 1.0,
    private val loops: Int = 1,
) : LocationSource {
    private var thread: HandlerThread? = null
    @Volatile private var stopped = false

    private class Row(val fixMs: Long, val arrivalMs: Long, val mps: Float, val hasSpeed: Boolean, val acc: Float?, val hAcc: Float, val lat: Double, val lon: Double)

    private fun rows(): List<Row> = context.assets.open("fixes.csv").bufferedReader().useLines { lines ->
        lines.drop(1).filter { it.isNotBlank() }.map { l ->
            val c = l.split(",")
            val a = c[4].toDouble()
            Row(c[1].toLong(), c[0].toLong(), c[2].toDouble().toFloat(), c[3].toBoolean(), if (a >= 0) a.toFloat() else null, c[5].toFloat(), c[6].toDouble(), c[7].toDouble())
        }.toList()
    }

    override fun start(onFix: (Fix) -> Unit, onError: (String) -> Unit) {
        val t = HandlerThread("ride-gps").also { it.start() }
        thread = t
        val handler = Handler(t.looper)
        val all = rows()
        // The golden run arms at 500 ms, so shift every time by (armed - 500).
        val base = armedAtMs - GOLDEN_ARMED_AT
        var delay = 0L
        var previous = 0L
        for (loop in 0 until loops) {
            val shift = base + loop * LOOP_MS
            for (row in all) {
                delay += ((row.arrivalMs + loop * LOOP_MS - previous).coerceAtLeast(0) / speedFactor).toLong()
                previous = row.arrivalMs + loop * LOOP_MS
                val fix = Fix(row.fixMs + shift, row.arrivalMs + shift, row.mps, row.hasSpeed, row.acc, row.hAcc, row.lat, row.lon)
                handler.postDelayed({ if (!stopped) onFix(fix) }, delay)
            }
        }
    }

    override fun stop() {
        stopped = true
        thread?.quitSafely()
    }

    companion object {
        const val GOLDEN_ARMED_AT = 500L
        const val LOOP_MS = 150_000L

        /** Overrides that play the golden scenario with every device present and every earbud command acknowledged. */
        fun overrides(context: Context, speedFactor: Double, loops: Int, events: MutableList<String>): ServiceOverrides {
            var base = 0L
            return ServiceOverrides(
                locationSource = { armed -> base = armed - GOLDEN_ARMED_AT; ReplayLocationSource(context, armed, speedFactor, loops) },
                probe = object : EnvironmentProbe {
                    override fun headphonesConnected() = true
                    override fun musicActive() = true
                    override fun budsConnected() = true
                },
                actions = object : RideActions {
                    override fun onSpeed(speedKmh: Double, fixTimeMs: Long) = Unit
                    override fun headphonesDisconnected() = Unit
                    override fun musicInactive() = Unit
                    override fun pauseAtStop() = Unit
                    override fun applyVolume(percent: Int) = Unit
                    override fun requestBudsMode(band: SpeedPolicy.Band, stillRequested: () -> Boolean, onResult: (String) -> Unit) =
                        onResult(T200Protocol.ACKNOWLEDGED)
                },
                onEffect = { effect, at ->
                    val t = at - base
                    when (effect) {
                        is Effect.MovingStarted -> synchronized(events) { events += "$t MOVING_SINCE" }
                        Effect.PauseAtStop -> synchronized(events) { events += "$t PAUSE_AT_STOP" }
                        is Effect.ApplyVolume -> synchronized(events) { events += "$t VOLUME ${effect.percent}" }
                        is Effect.RequestBudsMode -> synchronized(events) { events += "$t BUDS_MODE ${effect.mode}" }
                        else -> Unit
                    }
                },
            )
        }
    }
}
