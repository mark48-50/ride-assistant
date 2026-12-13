package com.example.rideassistant.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.rideassistant.RideApplication
import com.example.rideassistant.data.StoreState
import com.example.rideassistant.replay.ReplayLocationSource
import com.example.rideassistant.service.SpeedService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * The whole Compose app on screen while the real service plays the golden ride, twice back to
 * back at real speed (about five minutes). Frame metrics for the window are logged under tag
 * RideUiFrames. The dashboard gauge, clock, fuel panel and music card are all live during it.
 */
@RunWith(AndroidJUnit4::class)
class RideUiReplayTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val container get() = (context as RideApplication).container

    @Test fun fiveMinuteReplayRideKeepsTheUiSmooth() {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        org.junit.Assume.assumeTrue("pass -Pandroid.testInstrumentationRunnerArguments.rideReplay=true to run the five-minute replay", args.getString("rideReplay") == "true")
        val speed = args.getString("replaySpeed")?.toDouble() ?: 1.0
        val loops = args.getString("replayLoops")?.toInt() ?: 2
        runBlocking {
            container.settings.setTutorialSeen(true)
            container.settings.setSetupSeen(true)
            container.settings.setBikeSetupSeen(true)
            (container.store.open() as StoreState.Ready).repository.deleteAllRideData()
        }
        val events = mutableListOf<String>()
        container.overrides = ReplayLocationSource.overrides(context, speed, loops, events)
        val total = Collections.synchronizedList(ArrayList<Long>())
        val work = Collections.synchronizedList(ArrayList<Long>())
        var late = 0
        val thread = android.os.HandlerThread("ui-frames").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            total += m.getMetric(FrameMetrics.TOTAL_DURATION)
            work += m.getMetric(FrameMetrics.ANIMATION_DURATION) + m.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                m.getMetric(FrameMetrics.DRAW_DURATION) + m.getMetric(FrameMetrics.SYNC_DURATION)
            if (m.getMetric(FrameMetrics.TOTAL_DURATION) > m.getMetric(FrameMetrics.DEADLINE)) late++
        }
        val scenario = ActivityScenario.launch(RideActivity::class.java)
        Thread.sleep(2000)
        scenario.onActivity {
            it.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            it.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
        }
        context.startForegroundService(Intent(context, SpeedService::class.java))
        val end = System.currentTimeMillis() + (141_000L * loops / speed).toLong() + 10_000
        while (System.currentTimeMillis() < end) {
            Thread.sleep(500)
        }
        scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
        context.stopService(Intent(context, SpeedService::class.java))
        thread.quitSafely()
        val sorted = total.sorted()
        val workSorted = work.sorted()
        fun pct(list: List<Long>, p: Double) = if (list.isEmpty()) 0.0 else list[((list.size - 1) * p).toInt()] / 1e6
        val line = "frames=${sorted.size} total p50=${"%.2f".format(pct(sorted, .5))}ms p95=${"%.2f".format(pct(sorted, .95))}ms " +
            "p99=${"%.2f".format(pct(sorted, .99))}ms max=${"%.2f".format(pct(sorted, 1.0))}ms " +
            "cpuWork p50=${"%.2f".format(pct(workSorted, .5))}ms p95=${"%.2f".format(pct(workSorted, .95))}ms " +
            "pastDeadline=$late over16.7=${sorted.count { it > 16_700_000 }} over33=${sorted.count { it > 33_000_000 }} events=${synchronized(events) { events.size }}"
        Log.i("RideUiFrames", line)
        scenario.close()
        assertTrue("no frames measured", sorted.size > 100)
    }
}
