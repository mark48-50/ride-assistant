package com.example.rideassistant.ui

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.FrameMetrics
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.activity.compose.setContent
import com.example.rideassistant.ui.components.GaugeState
import com.example.rideassistant.ui.components.SpeedGauge
import com.example.rideassistant.ui.theme.RideColors
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/**
 * Drives the gauge through a sweep and a random-walk speed for 12 seconds and records every frame's
 * duration from the platform's FrameMetrics. The numbers are logged under tag GaugeFrames and
 * collected into MIGRATION_NOTES.md. The only hard assertion is that frames were produced; the
 * 8.3 ms target is reported, not enforced, because a debuggable build is not the shipping build.
 */
class GaugeFrameTimeTest {
    private val scenario = androidx.test.core.app.ActivityScenario.launch(ComponentActivity::class.java)

    @Test fun gaugeFramesWhileAnimating() {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue("pass -Pandroid.testInstrumentationRunnerArguments.frameTimes=true to measure frame times", args.getString("frameTimes") == "true")
        val state = GaugeState()
        val total = Collections.synchronizedList(ArrayList<Long>())
        val draw = Collections.synchronizedList(ArrayList<Long>())
        val work = Collections.synchronizedList(ArrayList<Long>())
        val gpu = Collections.synchronizedList(ArrayList<Long>())
        var late = 0
        val thread = android.os.HandlerThread("frame-metrics").apply { start() }
        scenario.onActivity { it.setContent { Box(Modifier.fillMaxSize().background(RideColors.Back)) { SpeedGauge(state, Modifier.fillMaxSize()) } } }
        Thread.sleep(1500)
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            total += metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            draw += metrics.getMetric(FrameMetrics.DRAW_DURATION)
            work += metrics.getMetric(FrameMetrics.ANIMATION_DURATION) + metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                metrics.getMetric(FrameMetrics.DRAW_DURATION) + metrics.getMetric(FrameMetrics.SYNC_DURATION)
            gpu += metrics.getMetric(FrameMetrics.GPU_DURATION)
            if (metrics.getMetric(FrameMetrics.TOTAL_DURATION) > metrics.getMetric(FrameMetrics.DEADLINE)) late++
        }
        scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        scenario.onActivity { state.setRange(120); state.sweep() }
        val random = java.util.Random(7)
        var speed = 0f
        val end = System.nanoTime() + 12_000_000_000L
        while (System.nanoTime() < end) {
            speed = (speed + (random.nextFloat() - 0.45f) * 9f).coerceIn(0f, 118f)
            val shown = speed
            scenario.onActivity { state.setSpeed(shown, android.os.SystemClock.elapsedRealtime()) }
            Thread.sleep(250)
        }
        scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
        thread.quitSafely()
        val sorted = total.sorted()
        val drawSorted = draw.sorted()
        val workSorted = work.sorted()
        val gpuSorted = gpu.sorted()
        fun pct(list: List<Long>, p: Double) = if (list.isEmpty()) 0.0 else list[((list.size - 1) * p).toInt()] / 1e6
        var refresh = 0f
        scenario.onActivity { refresh = it.display?.refreshRate ?: 0f }
        val line = "frames=${sorted.size} refresh=${refresh}Hz total p50=${"%.2f".format(pct(sorted, .5))}ms p95=${"%.2f".format(pct(sorted, .95))}ms " +
            "p99=${"%.2f".format(pct(sorted, .99))}ms max=${"%.2f".format(pct(sorted, 1.0))}ms draw p95=${"%.2f".format(pct(drawSorted, .95))}ms " +
            "cpuWork p50=${"%.2f".format(pct(workSorted, .5))}ms p95=${"%.2f".format(pct(workSorted, .95))}ms gpu p95=${"%.2f".format(pct(gpuSorted, .95))}ms " +
            "pastDeadline=$late over16.7=${sorted.count { it > 16_700_000 }}"
        Log.i("GaugeFrames", line)
        println("GaugeFrames: $line")
        assertTrue("no frames were measured", sorted.size > 30)
    }
}
